/*
 * Copyright 2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.openehealth.ipf.tutorials.xds.registry.search;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.authz.AuthorizationDecisionPoint;
import org.openehealth.ipf.tutorials.xds.registry.authz.AuthorizedPager;
import org.openehealth.ipf.tutorials.xds.registry.authz.DemoDecisionPoint;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * The result pager serves the paging half of the ordering and paging extension of ITI-18, and enforces the
 * result set against the {@link AuthorizationDecisionPoint} on the way. The requested window arrives in the
 * ebRS pagination attributes of the AdhocQueryRequest.
 * <p>
 * Windowing only happens for queries that return a single kind of object, which
 * {@link QueryType#isPageable()} decides. A query such as GetSubmissionSetAndContents returns sets,
 * folders, documents and the associations tying them together, and there is no sensible reading of "the
 * second page" of that: cutting the lists would answer with associations whose endpoints are no longer in
 * the response. The request validator rejects such a request before it gets here; this guard keeps the
 * rule true for a route that does not validate.
 * <p>
 * Results are enforced on every path rather than only on the paged one. Whether a consumer asked for a
 * window must not decide whether policy applies. The lazy fill of {@link AuthorizedPager} is an economy a
 * bounded window makes available, not the enforcement itself. A {@code Get...} query is the second phase
 * of a two-phase query, where the requestor names the UUIDs it already holds. It has to pass the same
 * policy, or the second phase becomes a way around the first.
 * <p>
 * Documents, folders and submission sets are each enforced, because each of them is what a stored query
 * may search for and each carries metadata a policy can read. Associations are the exception this
 * demonstration leaves open: they are returned unfiltered even when they point at a denied object, which
 * hands the consumer the identifier of something it may not see.
 *
 * @author Christian Ohr
 * @see ResultSorter
 * @since 6.2
 */
@Slf4j
public class ResultPager {

    /**
     * Fills a window of the result set the requestor is allowed to see, deciding as few document entries
     * as it can. Defaulted so that paging works unconfigured; a deployment replaces the decision point
     * behind it with one that evaluates real policy.
     */
    @Getter @Setter
    private AuthorizedPager pager = defaultPager();

    /**
     * Match set size at or below which {@code totalResultCount} is still reported.
     * <p>
     * The only honest total over an enforced result set is the size of the <em>authorized</em> set.
     * Producing it means deciding the entire match set to answer one window. That is the cost the lazy
     * fill exists to avoid, and work thrown away if the consumer never asks for a second page. Reporting the
     * size of the <em>match</em> set instead would be worse than saying nothing: it is not the number the
     * consumer will page to, and the difference between it and what arrives says exactly how many
     * documents are being withheld. So the total is reported in the one case where it is honest anyway,
     * which is a match set small enough that deciding all of it is cheap regardless, and omitted above it. An
     * absent total is a defined answer; the consumer detects the end of the set by the short page.
     */
    @Getter @Setter
    private int totalCountThreshold = 50;

    /**
     * Reduces the results of the response to what the requestor of the context may see, and to the window
     * the request asks for. Ordering has to happen before, see {@link ResultSorter}.
     *
     * @throws XDSMetaDataException with {@link ValidationMessage#START_INDEX_BEYOND_END} if the window
     *                              starts past the end of the authorized result set
     */
    public void authorizeAndPage(QueryContext context) {
        var request = context.getReq();
        var response = context.getResp();
        var requestor = context.getRequestor();

        if ((request.getStartIndex() == null && request.getMaxResults() == null)
                || !context.query().getType().isPageable()) {
            // No window to fill, so there is no prefix to find and nothing to stop early for: every
            // match gets decided. This is also the path every Get... query takes.
            RESULT_LISTS.forEach(list -> authorizeAll(requestor, list, response));
            return;
        }

        // A pageable query searches for one kind of object, such as FindDocuments for documents, FindFolders
        // for folders and FindSubmissionSets for submission sets. So the window applies to whichever list
        // came back with something in it. Which one it was no longer matters once the result is empty:
        // the rules below read the same for all three.
        var windowed = RESULT_LISTS.stream()
                .filter(list -> !list.get(response).isEmpty())
                .findFirst()
                .orElse(RESULT_LISTS.get(0));
        RESULT_LISTS.stream()
                .filter(list -> list != windowed)
                .forEach(list -> authorizeAll(requestor, list, response));
        fillWindow(requestor, windowed, request, response);
    }

    private <T extends XDSMetaClass> void fillWindow(String requestor, ResultList<T> windowed,
                                                     QueryRegistry request, QueryResponse response) {
        var matched = windowed.get(response);

        // A start index at or below zero means "from the beginning", and a negative maxResults means
        // unbounded. ebRS defaults both attributes and cannot tell absent from zero on arrival.
        var from = Math.max(request.getStartIndex() != null ? request.getStartIndex() : 0, 0);
        var limit = (request.getMaxResults() == null || request.getMaxResults() < 0) ? null : request.getMaxResults();

        if (matched.size() <= totalCountThreshold) {
            // Small enough that deciding all of it is cheap regardless, which is the one case in which a
            // total can be reported honestly: it is the size of the authorized set, not of the match set.
            var authorized = authorizeAll(requestor, matched);

            // A window starting past the end is refused rather than answered with an empty page, which
            // the consumer could not tell apart from a query that simply matched nothing. Offset zero is
            // exempt, because a search with no matches, or whose every match is denied, is a legitimate
            // empty answer, not a window out of range.
            if (from > 0 && from >= authorized.size()) {
                throw new XDSMetaDataException(ValidationMessage.START_INDEX_BEYOND_END, from);
            }

            // in long, because from + limit overflows for a maxResults near Integer.MAX_VALUE
            var to = (limit != null) ? (int) Math.min((long) from + limit, authorized.size()) : authorized.size();
            windowed.set(response, new ArrayList<>(authorized.subList(from, to)));
            response.setTotalResultCount(authorized.size());
            response.setStartIndex(from);
            return;
        }

        // Above the threshold the total is omitted, and with it the only thing that could have answered
        // a count-only request: maxResults=0 asks for a number this registry has declined to produce.
        if (limit != null && limit == 0) {
            windowed.set(response, new ArrayList<>());
            response.setStartIndex(from);
            return;
        }

        var page = pager.fill(requestor, matched.iterator(), from, limit);

        // The one case that costs a full scan and a full pass of enforcement, and there is nothing
        // cheaper: the registry cannot know the size of the authorized set without producing it. It is
        // pathological by construction, because a consumer paging in sequence reaches a short page first.
        if (from > 0 && page.getEntries().isEmpty()) {
            throw new XDSMetaDataException(ValidationMessage.START_INDEX_BEYOND_END, from);
        }

        log.debug("decided {} of {} matched {} to fill a window of {} at {}",
                page.getDecided(), matched.size(), windowed.name(), page.getEntries().size(), from);

        windowed.set(response, page.getEntries());
        response.setStartIndex(from);
    }

    /**
     * A response list a stored query can return a window of.
     */
    private record ResultList<T extends XDSMetaClass>(
            String name,
            Function<QueryResponse, List<T>> getter,
            BiConsumer<QueryResponse, List<T>> setter) {

        List<T> get(QueryResponse response) {
            return getter.apply(response);
        }

        void set(QueryResponse response, List<T> entries) {
            setter.accept(response, entries);
        }
    }

    /**
     * The response lists a stored query can return a window of, in the order they are looked at.
     * Associations are not among them: they tie other objects together, so a window over them would
     * answer with associations whose endpoints are no longer in the response.
     */
    private static final List<ResultList<?>> RESULT_LISTS = List.of(
            new ResultList<>("documentEntries", QueryResponse::getDocumentEntries, QueryResponse::setDocumentEntries),
            new ResultList<>("folders", QueryResponse::getFolders, QueryResponse::setFolders),
            new ResultList<>("submissionSets", QueryResponse::getSubmissionSets, QueryResponse::setSubmissionSets));

    private <T extends XDSMetaClass> void authorizeAll(String requestor, ResultList<T> list, QueryResponse response) {
        list.set(response, authorizeAll(requestor, list.get(response)));
    }

    /**
     * Enforces the policy over a whole list, in blocks. Used where no window bounds the work: a query
     * that asked for no page, and every {@code Get...} query.
     */
    private <T extends XDSMetaClass> List<T> authorizeAll(String requestor, List<T> entries) {
        return entries.isEmpty() ? entries : pager.fill(requestor, entries.iterator(), 0, null).getEntries();
    }

    private static AuthorizedPager defaultPager() {
        var pager = new AuthorizedPager();
        pager.setDecisionPoint(new DemoDecisionPoint());
        return pager;
    }
}
