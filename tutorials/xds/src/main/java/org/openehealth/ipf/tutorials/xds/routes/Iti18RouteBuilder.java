/*
 * Copyright 2009 the original author or authors.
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
package org.openehealth.ipf.tutorials.xds.routes;

import lombok.Getter;
import lombok.Setter;
import org.apache.camel.Predicate;
import org.apache.camel.builder.RouteBuilder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindFoldersQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindSubmissionSetsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetByIdAndCodesQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryReturnType;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.tutorials.xds.model.QueryContext;
import org.openehealth.ipf.tutorials.xds.search.ResultPager;
import org.openehealth.ipf.tutorials.xds.search.ResultSorter;
import org.openehealth.ipf.tutorials.xds.search.Search;
import org.openehealth.ipf.tutorials.xds.store.MetadataStore;
import org.openehealth.ipf.tutorials.xds.search.SearchResult;

import java.util.Map;
import java.util.Set;

import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.FIND_DOCUMENTS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.FIND_DOCUMENTS_EXCLUDE;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.FIND_FOLDERS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.FIND_SUBMISSION_SETS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_ASSOCIATIONS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_DOCUMENTS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_DOCUMENTS_AND_ASSOCIATIONS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_FOLDERS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_FOLDERS_FOR_DOCUMENT;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_FOLDER_AND_CONTENTS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_RELATED_DOCUMENTS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_SUBMISSION_SETS;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryType.GET_SUBMISSION_SET_AND_CONTENTS;
import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti18RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti18ResponseValidator;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.ASSOCIATIONS;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.ASSOCIATION_TYPES;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.DOCUMENTS;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.FOLDERS;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.SUBMISSION_SETS;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.UNIQUE_ID;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.UNIQUE_IDS;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.UUID;
import static org.openehealth.ipf.tutorials.xds.model.QueryContextExtractor.UUIDS;
import static org.openehealth.ipf.tutorials.xds.routes.RegRepProcessors.fail;
import static org.openehealth.ipf.tutorials.xds.routes.RegRepProcessors.withQuery;
import static org.openehealth.ipf.tutorials.xds.search.ResultProjection.toObjectRefs;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_ASSOCIATION;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_ASSOCIATION_TARGET;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_FOLDER;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_SUBMISSION_SET;

/**
 * Route builder for ITI-18.
 * <p>
 * The message body is a {@link QueryContext} from the moment the request is validated. Each stored query
 * has a route of its own, which collects its results into the response by a sequence of searches.
 *
 * @author Jens Riemschneider
 */
public class Iti18RouteBuilder extends RouteBuilder {

    /**
     * Enforces the policy over the results and cuts them to the window the consumer asked for.
     */
    @Getter @Setter
    private ResultPager resultPager = new ResultPager();

    /** The metadata of the registry. */
    @Getter @Setter
    private MetadataStore metadataStore;

    private <E, R> Search<QueryContext, E, R> search(SearchResult<E, R> result) {
        return Search.search(result, metadataStore);
    }

    @Override
    public void configure() {
        errorHandler(noErrorHandler());

        // Entry point for Stored Query
        from("xds-iti18:xds-iti18?features=#loggingFeature")
            .process(iti18RequestValidator())
            .transform().body(QueryRegistry.class, (request, headers) ->
                    new QueryContext(request, new QueryResponse(SUCCESS), requestorOf(headers)))
            // Dispatch to the correct query implementation
            .choice()
                .when(queryType(FIND_DOCUMENTS, FIND_DOCUMENTS_EXCLUDE)).to("direct:findDocuments")
                .when(queryType(FIND_SUBMISSION_SETS)).to("direct:findSubmissionSets")
                .when(queryType(FIND_FOLDERS)).to("direct:findFolders")
                .when(queryType(GET_SUBMISSION_SET_AND_CONTENTS)).to("direct:getSubmissionSetAndContents")
                .when(queryType(GET_DOCUMENTS)).to("direct:getDocuments")
                .when(queryType(GET_FOLDER_AND_CONTENTS)).to("direct:getFolderAndContents")
                .when(queryType(GET_FOLDERS)).to("direct:getFolders")
                .when(queryType(GET_SUBMISSION_SETS)).to("direct:getSubmissionSets")
                .when(queryType(GET_ASSOCIATIONS)).to("direct:getAssociations")
                .when(queryType(GET_DOCUMENTS_AND_ASSOCIATIONS)).to("direct:getDocumentsAndAssociations")
                .when(queryType(GET_FOLDERS_FOR_DOCUMENT)).to("direct:getFoldersForDocument")
                .when(queryType(GET_RELATED_DOCUMENTS)).to("direct:getRelatedDocuments")
                .otherwise().process(fail(ValidationMessage.UNKNOWN_QUERY_TYPE))
            .end()
            // Apply the ordering, the policy and the window the consumer asked for, in this order -- a
            // window into an undefined order can repeat and skip entries -- and before a projection to
            // object references takes the metadata the policy reads out of the result
            .process(withQuery(ResultSorter::sort))
            .process(withQuery(context -> resultPager.authorizeAndPage(context)))
            // Convert to object references if requested
            .choice()
                .when().body(QueryContext.class, context ->
                context.getReq().getReturnType() == QueryReturnType.OBJECT_REF)
                    .to("direct:convertToObjRefs")
            .end()
            .transform().body(QueryContext.class, QueryContext::getResp)
            .process(iti18ResponseValidator());    // This includes the check for RESULT_NOT_SINGLE_PATIENT

        // Converts all results into ObjectReferences
        from("direct:convertToObjRefs")
            .process(withQuery(toObjectRefs(SUBMISSION_SETS)))
            .process(withQuery(toObjectRefs(DOCUMENTS)))
            .process(withQuery(toObjectRefs(FOLDERS)))
            .process(withQuery(toObjectRefs(ASSOCIATIONS)));

        // FindDocumentsQuery logic -- this also serves FindDocumentsExclude, which searches the same
        // document entries and only adds parameters naming what shall not be returned, so the whole
        // difference is in the matching and no separate search is needed. Note that the option is
        // defined for XDS.b only (ITI TF-1: 10.2.12), and the request validator refuses the query for
        // ITI-38.
        from("direct:findDocuments")
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                    .byQuery(QueryContext::query)
                    .byPatientId(context -> context.query(FindDocumentsQuery.class).getPatientId())
                    .into(DOCUMENTS)));

        // FindSubmissionSetsQuery logic
        from("direct:findSubmissionSets")
            .process(withQuery(search(FOR_SUBMISSION_SET)
                    .byQuery(QueryContext::query)
                    .byPatientId(context -> context.query(FindSubmissionSetsQuery.class).getPatientId())
                    .into(SUBMISSION_SETS)));

        // FindFoldersQuery logic
        from("direct:findFolders")
            .process(withQuery(search(FOR_FOLDER)
                    .byQuery(QueryContext::query)
                    .byPatientId(context -> context.query(FindFoldersQuery.class).getPatientId())
                    .into(FOLDERS)));

        // GetDocumentsQuery logic
        from("direct:getDocuments")
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byUniqueIds(UNIQUE_IDS)
                .byUuids(UUIDS)
                .into(DOCUMENTS)));

        // GetFoldersQuery logic
        from("direct:getFolders")
            .process(withQuery(search(FOR_FOLDER)
                .byUniqueIds(UNIQUE_IDS)
                .byUuids(UUIDS)
                .into(FOLDERS)));

        // GetDocumentsAndAssociationsQuery logic
        from("direct:getDocumentsAndAssociations")
            .to("direct:getDocuments")
            .process(withQuery(search(FOR_ASSOCIATION)
                .byTargets(DOCUMENTS)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .bySources(DOCUMENTS)
                .into(ASSOCIATIONS)));

        // getFoldersForDocumentQuery logic
        from("direct:getFoldersForDocument")
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byUniqueId(UNIQUE_ID)
                .byUuid(UUID)
                .into(QueryContext::getDoc)))
            .process(withQuery(search(FOR_ASSOCIATION_SOURCE)
                .havingMember()
                .byTargets(QueryContext::getDoc)
                .into(QueryContext::getSources)))
            .process(withQuery(search(FOR_FOLDER)
                .byUuids(QueryContext::getSources)
                .into(FOLDERS)));

        // GetRelatedDocumentsQuery logic
        from("direct:getRelatedDocuments")
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byUniqueId(UNIQUE_ID)
                .byUuid(UUID)
                .into(QueryContext::getDoc)))
            .process(withQuery(search(FOR_ASSOCIATION_SOURCE)
                .types(ASSOCIATION_TYPES)
                .byTargets(QueryContext::getDoc)
                .into(QueryContext::getSources)))
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byUuids(QueryContext::getSources)
                .into(QueryContext::getSourceDocs)))
            .process(withQuery(search(FOR_ASSOCIATION_TARGET)
                .types(ASSOCIATION_TYPES)
                .bySources(QueryContext::getDoc)
                .into(QueryContext::getTargets)))
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byUuids(QueryContext::getTargets)
                .into(QueryContext::getTargetDocs)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .types(ASSOCIATION_TYPES)
                .bySources(QueryContext::getSourceDocs)
                .byTargets(QueryContext::getDoc)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .types(ASSOCIATION_TYPES)
                .bySources(QueryContext::getDoc)
                .byTargets(QueryContext::getTargetDocs)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_DOCUMENT_ENTRY)
                .byReferenced(ASSOCIATIONS)
                .into(DOCUMENTS)));

        // GetSubmissionSetQuery logic
        from("direct:getSubmissionSets")
            .process(withQuery(search(FOR_ASSOCIATION_SOURCE)
                .havingMember()
                .byTargetUuids(UUIDS)
                .into(QueryContext::getSources)))
            .process(withQuery(search(FOR_SUBMISSION_SET)
                .byUuids(QueryContext::getSources)
                .into(SUBMISSION_SETS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember()
                .bySources(SUBMISSION_SETS)
                .byTargetUuids(UUIDS)
                .into(ASSOCIATIONS)));

        // GetAssociationsQuery logic
        from("direct:getAssociations")
            .process(withQuery(search(FOR_ASSOCIATION)
                .bySourceUuids(UUIDS)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .byTargetUuids(UUIDS)
                .into(ASSOCIATIONS)));

        // GetFolderAndContentsQuery logic
        from("direct:getFolderAndContents")
            .process(withQuery(search(FOR_FOLDER)
                .byUniqueId(UNIQUE_ID)
                .byUuid(UUID)
                .into(FOLDERS)))
            .process(withQuery(search(FOR_ASSOCIATION_TARGET)
                .havingMember()
                .bySources(FOLDERS)
                .into(QueryContext::getMembers)))
            .process(withQuery(searchMemberDocuments()))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember()
                .bySources(FOLDERS)
                .byTargets(DOCUMENTS)
                .into(ASSOCIATIONS)));

        // GetSubmissionSetAndContentsQuery logic
        from("direct:getSubmissionSetAndContents")
            .process(withQuery(search(FOR_SUBMISSION_SET)
                .byUniqueId(UNIQUE_ID)
                .byUuid(UUID)
                .into(SUBMISSION_SETS)))
            .process(withQuery(search(FOR_ASSOCIATION_TARGET)
                .havingMember()
                .bySources(SUBMISSION_SETS)
                .into(QueryContext::getMembers)))
            .process(withQuery(searchMemberDocuments()))
            .process(withQuery(search(FOR_FOLDER)
                .byUuids(QueryContext::getMembers)
                .into(FOLDERS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember()
                .bySources(SUBMISSION_SETS)
                .byTargets(DOCUMENTS)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember().bySources(SUBMISSION_SETS)
                .byTargets(FOLDERS)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember()
                .bySources(FOLDERS)
                .byTargets(DOCUMENTS)
                .into(ASSOCIATIONS)))
            .process(withQuery(search(FOR_ASSOCIATION)
                .havingMember()
                .bySources(SUBMISSION_SETS)
                .byTargets(ASSOCIATIONS)
                .into(ASSOCIATIONS)));
    }

    /**
     * The documents among the members of the folder or submission set a Get...AndContents query asks
     * for, restricted by the codes and document entry types the query names.
     */
    private Search<QueryContext, DocumentEntry, DocumentEntry> searchMemberDocuments() {
        return search(FOR_DOCUMENT_ENTRY)
                .havingConfidentialityCodes(context -> context.query(GetByIdAndCodesQuery.class).getConfidentialityCodes())
                .havingFormatCodes(context -> context.query(GetByIdAndCodesQuery.class).getFormatCodes())
                .havingEntryTypes(context -> context.query(GetByIdAndCodesQuery.class).getDocumentEntryTypes())
                .byUuids(QueryContext::getMembers)
                .into(DOCUMENTS);
    }

    private static Predicate queryType(QueryType... types) {
        var accepted = Set.of(types);
        return exchange -> accepted.contains(
                exchange.getIn().getBody(QueryContext.class).query().getType());
    }

    /**
     * Whoever the query arrived on behalf of. This tutorial has no security context, so everyone is the
     * same anonymous requestor unless a header says otherwise; a registry reads the subject of the SAML
     * assertion or JWT the transaction carries, and its entitlements are what the decision point decides
     * against.
     */
    static String requestorOf(Map<String, Object> headers) {
        return headers.get("requestor") instanceof String requestor ? requestor : "anonymous";
    }
}
