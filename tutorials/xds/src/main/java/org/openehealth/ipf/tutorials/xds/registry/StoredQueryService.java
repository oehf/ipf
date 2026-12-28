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
package org.openehealth.ipf.tutorials.xds.registry;

import lombok.Getter;
import lombok.Setter;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FetchQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDispensesQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsByReferenceIdForMultiplePatientsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsByReferenceIdQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsByTitleQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsExcludeQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsForMultiplePatientsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindFoldersForMultiplePatientsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindFoldersQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindMedicationAdministrationsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindMedicationListQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindMedicationTreatmentPlansQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindPrescriptionsForDispenseQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindPrescriptionsForValidationQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindPrescriptionsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindSubmissionSetsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetAllQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetAssociationsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetByIdAndCodesQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetDocumentsAndAssociationsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetFolderAndContentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetFoldersForDocumentQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetFoldersQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetRelatedDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetSubmissionSetAndContentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetSubmissionSetsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.Query;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryReturnType;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SubscriptionForDocumentEntryQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SubscriptionForFolderQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SubscriptionForPatientIndependentDocumentEntryQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SubscriptionForPatientIndependentSubmissionSetQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SubscriptionForSubmissionSetQuery;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;
import org.openehealth.ipf.tutorials.xds.registry.search.ResultPager;
import org.openehealth.ipf.tutorials.xds.registry.search.ResultSorter;
import org.openehealth.ipf.tutorials.xds.registry.search.Search;
import org.openehealth.ipf.tutorials.xds.registry.search.SearchResult;
import org.openehealth.ipf.tutorials.xds.registry.store.MetadataStore;

import java.util.List;

import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;
import static org.openehealth.ipf.tutorials.xds.registry.model.QueryContextExtractor.ASSOCIATIONS;
import static org.openehealth.ipf.tutorials.xds.registry.model.QueryContextExtractor.DOCUMENTS;
import static org.openehealth.ipf.tutorials.xds.registry.model.QueryContextExtractor.FOLDERS;
import static org.openehealth.ipf.tutorials.xds.registry.model.QueryContextExtractor.SUBMISSION_SETS;
import static org.openehealth.ipf.tutorials.xds.registry.search.ResultProjection.toObjectRefs;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION_TARGET;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_FOLDER;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_SUBMISSION_SET;

/**
 * This service answers the stored queries of the document registry (ITI-18).
 * <p>
 * Each supported stored query is one method, which collects its results into the response by a sequence
 * of searches. The query is dispatched to it by the {@link Query.Visitor} of the query model, so a query
 * type nobody thought of handling is an error in this class rather than at runtime. The results are then
 * ordered, enforced and windowed, and projected to object references if the request asks for them.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public class StoredQueryService {

    /** The metadata of the registry. */
    @Getter @Setter
    private MetadataStore metadataStore;

    /** Enforces the policy over the results and cuts them to the window the consumer asked for. */
    @Getter @Setter
    private ResultPager resultPager = new ResultPager();

    /**
     * Answers a stored query.
     *
     * @param request   the stored query
     * @param requestor whoever the query arrived on behalf of, which the results are authorized against
     * @return the response
     * @throws XDSMetaDataException if the query is not supported, or the requested window starts past the
     *                              end of the result set
     */
    public QueryResponse answer(QueryRegistry request, String requestor) {
        var context = new QueryContext(request, new QueryResponse(SUCCESS), requestor);
        request.getQuery().accept(new Searches(context));

        // Apply the ordering, the policy and the window the consumer asked for, in this order, because a
        // window into an undefined order can repeat and skip entries. All of this comes before a projection
        // to object references, which takes the metadata the policy reads out of the result.
        ResultSorter.sort(context);
        resultPager.authorizeAndPage(context);
        if (request.getReturnType() == QueryReturnType.OBJECT_REF) {
            List.of(SUBMISSION_SETS, DOCUMENTS, FOLDERS, ASSOCIATIONS).forEach(results -> toObjectRefs(results).accept(context));
        }
        return context.getResp();
    }

    private <E extends RegistryObject, R> Search<QueryContext, E, R> search(SearchResult<E, R> result) {
        return Search.search(result, metadataStore);
    }

    /**
     * The searches of each stored query, collecting into the response of one context.
     */
    private class Searches implements Query.Visitor {

        private final QueryContext context;

        Searches(QueryContext context) {
            this.context = context;
        }

        // ----- Find queries

        @Override
        public void visit(FindDocumentsQuery query) {
            search(FOR_DOCUMENT_ENTRY)
                    .byQuery(c -> query)
                    .byPatientId(c -> query.getPatientId())
                    .into(DOCUMENTS)
                    .accept(context);
        }

        /**
         * FindDocumentsExclude searches the same document entries and only adds parameters naming what shall
         * not be returned, so the whole difference is in the matching. Note that the option is defined for
         * XDS.b only (ITI TF-1: 10.2.12), and the request validator refuses the query for ITI-38.
         */
        @Override
        public void visit(FindDocumentsExcludeQuery query) {
            visit((FindDocumentsQuery) query);
        }

        @Override
        public void visit(FindSubmissionSetsQuery query) {
            search(FOR_SUBMISSION_SET)
                    .byQuery(c -> query)
                    .byPatientId(c -> query.getPatientId())
                    .into(SUBMISSION_SETS)
                    .accept(context);
        }

        @Override
        public void visit(FindFoldersQuery query) {
            search(FOR_FOLDER)
                    .byQuery(c -> query)
                    .byPatientId(c -> query.getPatientId())
                    .into(FOLDERS)
                    .accept(context);
        }

        // ----- Get queries

        @Override
        public void visit(GetDocumentsQuery query) {
            search(FOR_DOCUMENT_ENTRY)
                    .byUniqueIds(c -> query.getUniqueIds())
                    .byUuids(c -> query.getUuids())
                    .into(DOCUMENTS)
                    .accept(context);
        }

        @Override
        public void visit(GetFoldersQuery query) {
            search(FOR_FOLDER)
                    .byUniqueIds(c -> query.getUniqueIds())
                    .byUuids(c -> query.getUuids())
                    .into(FOLDERS)
                    .accept(context);
        }

        @Override
        public void visit(GetDocumentsAndAssociationsQuery query) {
            search(FOR_DOCUMENT_ENTRY)
                    .byUniqueIds(c -> query.getUniqueIds())
                    .byUuids(c -> query.getUuids())
                    .into(DOCUMENTS)
                    .accept(context);
            search(FOR_ASSOCIATION).byTargets(DOCUMENTS).into(ASSOCIATIONS).accept(context);
            search(FOR_ASSOCIATION).bySources(DOCUMENTS).into(ASSOCIATIONS).accept(context);
        }

        @Override
        public void visit(GetAssociationsQuery query) {
            search(FOR_ASSOCIATION).bySourceUuids(c -> query.getUuids()).into(ASSOCIATIONS).accept(context);
            search(FOR_ASSOCIATION).byTargetUuids(c -> query.getUuids()).into(ASSOCIATIONS).accept(context);
        }

        @Override
        public void visit(GetFoldersForDocumentQuery query) {
            var document = search(FOR_DOCUMENT_ENTRY)
                    .byUniqueId(c -> query.getUniqueId())
                    .byUuid(c -> query.getUuid())
                    .find(context);
            var folderUuids = search(FOR_ASSOCIATION_SOURCE)
                    .havingMember()
                    .byTargets(c -> document)
                    .find(context);
            search(FOR_FOLDER).byUuids(c -> folderUuids).into(FOLDERS).accept(context);
        }

        /**
         * The documents related to one document by associations of the queried types, in either direction,
         * together with those associations.
         */
        @Override
        public void visit(GetRelatedDocumentsQuery query) {
            var document = search(FOR_DOCUMENT_ENTRY)
                    .byUniqueId(c -> query.getUniqueId())
                    .byUuid(c -> query.getUuid())
                    .find(context);
            var sourceUuids = search(FOR_ASSOCIATION_SOURCE)
                    .byTypes(c -> query.getAssociationTypes())
                    .byTargets(c -> document)
                    .find(context);
            var sourceDocuments = search(FOR_DOCUMENT_ENTRY).byUuids(c -> sourceUuids).find(context);
            var targetUuids = search(FOR_ASSOCIATION_TARGET)
                    .byTypes(c -> query.getAssociationTypes())
                    .bySources(c -> document)
                    .find(context);
            var targetDocuments = search(FOR_DOCUMENT_ENTRY).byUuids(c -> targetUuids).find(context);
            search(FOR_ASSOCIATION)
                    .byTypes(c -> query.getAssociationTypes())
                    .bySources(c -> sourceDocuments)
                    .byTargets(c -> document)
                    .into(ASSOCIATIONS)
                    .accept(context);
            search(FOR_ASSOCIATION)
                    .byTypes(c -> query.getAssociationTypes())
                    .bySources(c -> document)
                    .byTargets(c -> targetDocuments)
                    .into(ASSOCIATIONS)
                    .accept(context);
            search(FOR_DOCUMENT_ENTRY).byReferenced(ASSOCIATIONS).into(DOCUMENTS).accept(context);
        }

        @Override
        public void visit(GetSubmissionSetsQuery query) {
            var submissionSetUuids = search(FOR_ASSOCIATION_SOURCE)
                    .havingMember()
                    .byTargetUuids(c -> query.getUuids())
                    .find(context);
            search(FOR_SUBMISSION_SET).byUuids(c -> submissionSetUuids).into(SUBMISSION_SETS).accept(context);
            search(FOR_ASSOCIATION)
                    .havingMember()
                    .bySources(SUBMISSION_SETS)
                    .byTargetUuids(c -> query.getUuids())
                    .into(ASSOCIATIONS)
                    .accept(context);
        }

        @Override
        public void visit(GetFolderAndContentsQuery query) {
            search(FOR_FOLDER)
                    .byUniqueId(c -> query.getUniqueId())
                    .byUuid(c -> query.getUuid())
                    .into(FOLDERS)
                    .accept(context);
            var memberUuids = search(FOR_ASSOCIATION_TARGET).havingMember().bySources(FOLDERS).find(context);
            searchMemberDocuments(query, memberUuids);
            search(FOR_ASSOCIATION)
                    .havingMember()
                    .bySources(FOLDERS)
                    .byTargets(DOCUMENTS)
                    .into(ASSOCIATIONS)
                    .accept(context);
        }

        @Override
        public void visit(GetSubmissionSetAndContentsQuery query) {
            search(FOR_SUBMISSION_SET)
                    .byUniqueId(c -> query.getUniqueId())
                    .byUuid(c -> query.getUuid())
                    .into(SUBMISSION_SETS)
                    .accept(context);
            var memberUuids = search(FOR_ASSOCIATION_TARGET).havingMember().bySources(SUBMISSION_SETS).find(context);
            searchMemberDocuments(query, memberUuids);
            search(FOR_FOLDER).byUuids(c -> memberUuids).into(FOLDERS).accept(context);
            search(FOR_ASSOCIATION).havingMember().bySources(SUBMISSION_SETS).byTargets(DOCUMENTS).into(ASSOCIATIONS).accept(context);
            search(FOR_ASSOCIATION).havingMember().bySources(SUBMISSION_SETS).byTargets(FOLDERS).into(ASSOCIATIONS).accept(context);
            search(FOR_ASSOCIATION).havingMember().bySources(FOLDERS).byTargets(DOCUMENTS).into(ASSOCIATIONS).accept(context);
            // A submission set may also add its documents to folders it does not contain itself. These folder
            // memberships are members of the submission set, but their folders are not in FOLDERS.
            search(FOR_ASSOCIATION).havingMember().byUuids(c -> memberUuids).byTargets(DOCUMENTS).into(ASSOCIATIONS).accept(context);
            search(FOR_ASSOCIATION).havingMember().bySources(SUBMISSION_SETS).byTargets(ASSOCIATIONS).into(ASSOCIATIONS).accept(context);
        }

        /**
         * The documents among the members of the folder or submission set a Get...AndContents query asks
         * for, restricted by the codes and document entry types the query names.
         */
        private void searchMemberDocuments(GetByIdAndCodesQuery query, List<String> memberUuids) {
            search(FOR_DOCUMENT_ENTRY)
                    .havingConfidentialityCodes(c -> query.getConfidentialityCodes())
                    .havingFormatCodes(c -> query.getFormatCodes())
                    .havingEntryTypes(c -> query.getDocumentEntryTypes())
                    .byUuids(c -> memberUuids)
                    .into(DOCUMENTS)
                    .accept(context);
        }

        // ----- Queries this registry does not support

        @Override
        public void visit(FindDocumentsForMultiplePatientsQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindFoldersForMultiplePatientsQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(GetAllQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindDocumentsByReferenceIdQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindDocumentsByReferenceIdForMultiplePatientsQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FetchQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindMedicationTreatmentPlansQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindPrescriptionsQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindDispensesQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindMedicationAdministrationsQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindPrescriptionsForValidationQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindPrescriptionsForDispenseQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindMedicationListQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(FindDocumentsByTitleQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(SubscriptionForDocumentEntryQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(SubscriptionForFolderQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(SubscriptionForPatientIndependentDocumentEntryQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(SubscriptionForSubmissionSetQuery query) {
            unsupported(query);
        }

        @Override
        public void visit(SubscriptionForPatientIndependentSubmissionSetQuery query) {
            unsupported(query);
        }

        private void unsupported(Query query) {
            throw new XDSMetaDataException(ValidationMessage.UNKNOWN_QUERY_TYPE, query.getType());
        }
    }
}
