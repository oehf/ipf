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
package org.openehealth.ipf.tutorials.xds.model;

import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetByIdQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetByUuidQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetFromDocumentQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetRelatedDocumentsQuery;

import java.util.List;
import java.util.function.Function;

/**
 * Reads something out of a {@link QueryContext}: a list of the response under construction, an
 * intermediate result, or a query parameter. Searches read their keys through it and collect their
 * results into it.
 *
 * @param <T> type of what is read
 * @author Christian Ohr
 * @since 6.2
 */
@FunctionalInterface
public interface QueryContextExtractor<T> extends Function<QueryContext, T> {

    // ----- The response lists the searches collect into

    QueryContextExtractor<List<DocumentEntry>> DOCUMENTS = context ->
        context.getResp().getDocumentEntries();
    QueryContextExtractor<List<Folder>> FOLDERS = context ->
        context.getResp().getFolders();
    QueryContextExtractor<List<SubmissionSet>> SUBMISSION_SETS = context ->
        context.getResp().getSubmissionSets();
    QueryContextExtractor<List<Association>> ASSOCIATIONS = context ->
        context.getResp().getAssociations();

    // ----- Query parameters, by the query type that declares them. Reading one from a query that does not
    //       declare it fails with a ClassCastException, i.e. a query routed to the wrong search.

    QueryContextExtractor<String> UNIQUE_ID = context ->
        context.query(GetFromDocumentQuery.class).getUniqueId();
    QueryContextExtractor<String> UUID = context ->
        context.query(GetFromDocumentQuery.class).getUuid();
    QueryContextExtractor<List<String>> UNIQUE_IDS = context ->
        context.query(GetByIdQuery.class).getUniqueIds();
    QueryContextExtractor<List<String>> UUIDS = context ->
        context.query(GetByUuidQuery.class).getUuids();
    QueryContextExtractor<List<AssociationType>> ASSOCIATION_TYPES =
            context -> context.query(GetRelatedDocumentsQuery.class).getAssociationTypes();
}
