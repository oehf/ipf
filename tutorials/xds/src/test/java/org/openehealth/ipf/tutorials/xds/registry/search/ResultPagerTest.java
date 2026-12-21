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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.StoredQuery;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.authz.AuthorizedPager;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;

/**
 * Enforcement and windowing of a stored query's results, without a registry or a route around it. The
 * decision point permits the entries at odd positions, so that what is authorized differs from what
 * matched.
 *
 * @author Christian Ohr
 */
class ResultPagerTest {

    private final Set<String> requestors = new HashSet<>();
    private final ResultPager resultPager = new ResultPager();

    @BeforeEach
    void setUp() {
        var pager = new AuthorizedPager();
        pager.setDecisionPoint((requestor, block) -> {
            requestors.add(requestor);
            return block.stream()
                    .filter(entry -> positionOf(entry) % 2 == 1)
                    .map(XDSMetaClass::getEntryUuid)
                    .collect(Collectors.toSet());
        });
        resultPager.setPager(pager);
        resultPager.setTotalCountThreshold(10);
    }

    @Test
    void withoutAWindowEverythingIsEnforced() {
        var context = findDocuments(20, null, null);

        resultPager.authorizeAndPage(context);

        assertEquals(10, context.getResp().getDocumentEntries().size());
        assertNull(context.getResp().getTotalResultCount());
        assertNull(context.getResp().getStartIndex());
    }

    /** At or below the threshold the total is reported, and it is the size of the authorized set. */
    @Test
    void atTheThresholdTheAuthorizedTotalIsReported() {
        var context = findDocuments(10, 1, 2);

        resultPager.authorizeAndPage(context);

        assertEquals(List.of(3, 5), positions(context));
        assertEquals(5, context.getResp().getTotalResultCount());
        assertEquals(1, context.getResp().getStartIndex());
    }

    @Test
    void aboveTheThresholdTheTotalIsOmitted() {
        var context = findDocuments(11, 1, 2);

        resultPager.authorizeAndPage(context);

        assertEquals(List.of(3, 5), positions(context));
        assertNull(context.getResp().getTotalResultCount());
        assertEquals(1, context.getResp().getStartIndex());
    }

    @Test
    void aStartIndexPastTheEndIsRefusedAtTheThreshold() {
        // five of ten are authorized, so index 5 is one past the last
        assertStartIndexBeyondEnd(findDocuments(10, 5, 2));
    }

    @Test
    void aStartIndexPastTheEndIsRefusedAboveTheThreshold() {
        assertStartIndexBeyondEnd(findDocuments(20, 10, 2));
    }

    /** An empty answer at offset zero is a search that found nothing, not a window out of range. */
    @Test
    void anEmptyResultAtOffsetZeroIsAnEmptyPage() {
        var context = findDocuments(0, 0, 5);

        resultPager.authorizeAndPage(context);

        assertTrue(context.getResp().getDocumentEntries().isEmpty());
        assertEquals(0, context.getResp().getTotalResultCount());
    }

    @Test
    void aCountOnlyRequestIsAnsweredAtTheThreshold() {
        var context = findDocuments(10, 0, 0);

        resultPager.authorizeAndPage(context);

        assertTrue(context.getResp().getDocumentEntries().isEmpty());
        assertEquals(5, context.getResp().getTotalResultCount());
    }

    @Test
    void aCountOnlyRequestGetsNoCountAboveTheThreshold() {
        var context = findDocuments(11, 0, 0);

        resultPager.authorizeAndPage(context);

        assertTrue(context.getResp().getDocumentEntries().isEmpty());
        assertNull(context.getResp().getTotalResultCount());
    }

    /** A Get... query is not pageable, but it is enforced all the same. */
    @Test
    void aQueryThatIsNotPageableIsEnforcedButNotWindowed() {
        var context = context(new GetDocumentsQuery(), 20, 0, 2);

        resultPager.authorizeAndPage(context);

        assertEquals(10, context.getResp().getDocumentEntries().size());
        assertNull(context.getResp().getStartIndex());
    }

    @Test
    void theRequestorOfTheContextIsWhoGetsDecided() {
        resultPager.authorizeAndPage(findDocuments(20, 0, 2));

        assertEquals(Set.of("someone"), requestors);
    }

    private void assertStartIndexBeyondEnd(QueryContext context) {
        var exception = assertThrows(XDSMetaDataException.class, () -> resultPager.authorizeAndPage(context));
        assertEquals(ValidationMessage.START_INDEX_BEYOND_END, exception.getValidationMessage());
    }

    private static QueryContext findDocuments(int matches, Integer startIndex, Integer maxResults) {
        return context(new FindDocumentsQuery(), matches, startIndex, maxResults);
    }

    private static QueryContext context(StoredQuery query, int matches, Integer startIndex, Integer maxResults) {
        var request = new QueryRegistry(query);
        request.setStartIndex(startIndex);
        request.setMaxResults(maxResults);
        var context = new QueryContext(request, new QueryResponse(SUCCESS), "someone");
        context.getResp().setDocumentEntries(IntStream.rangeClosed(1, matches).mapToObj(position -> {
            var entry = new DocumentEntry();
            entry.setEntryUuid("urn:uuid:" + position);
            return entry;
        }).collect(Collectors.toList()));
        return context;
    }

    private static int positionOf(XDSMetaClass entry) {
        var uuid = entry.getEntryUuid();
        return Integer.parseInt(uuid.substring(uuid.lastIndexOf(':') + 1));
    }

    private static List<Integer> positions(QueryContext context) {
        return context.getResp().getDocumentEntries().stream().map(ResultPagerTest::positionOf).toList();
    }
}
