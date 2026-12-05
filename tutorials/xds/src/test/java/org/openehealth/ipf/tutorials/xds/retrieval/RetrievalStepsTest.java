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
package org.openehealth.ipf.tutorials.xds.retrieval;

import jakarta.activation.DataHandler;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.DocumentReference;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RetrieveDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorCode;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorInfo;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocument;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.tutorials.xds.helper.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.store.InMemoryDataStore;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Retrieval of documents from a store, without a repository or a route around it. Each requested
 * document is answered on its own.
 *
 * @author Christian Ohr
 */
class RetrievalStepsTest {

    private static final String REPOSITORY = "1.2.3.repository";

    private final InMemoryDataStore store = new InMemoryDataStore();

    @Test
    void allDocumentsFoundIsASuccess() {
        store("1.1", "text/xml");
        store("1.2", "application/pdf");

        var response = RetrievalSteps.retrieve(store, REPOSITORY, request(REPOSITORY, "1.1", REPOSITORY, "1.2"));

        assertEquals(Status.SUCCESS, response.getStatus());
        assertEquals(List.of("1.1", "1.2"), documentUniqueIds(response.getDocuments()));
        // each document comes back with the MIME type it was submitted with
        assertEquals(List.of("text/xml", "application/pdf"),
                response.getDocuments().stream().map(RetrievedDocument::getMimeType).toList());
        assertEquals(List.of(), response.getErrors());
    }

    @Test
    void someDocumentsFoundIsAPartialSuccessNamingTheOthers() {
        store("1.1", "text/xml");

        var response = RetrievalSteps.retrieve(store, REPOSITORY,
                request(REPOSITORY, "1.1", REPOSITORY, "1.9", "9.9.other", "1.1"));

        assertEquals(Status.PARTIAL_SUCCESS, response.getStatus());
        assertEquals(List.of("1.1"), documentUniqueIds(response.getDocuments()));
        assertEquals(List.of(ErrorCode.DOCUMENT_UNIQUE_ID_ERROR, ErrorCode.UNKNOWN_REPOSITORY_ID),
                response.getErrors().stream().map(ErrorInfo::getErrorCode).toList());
        assertEquals(List.of("1.9", "1.1"), response.getErrors().stream().map(ErrorInfo::getLocation).toList());
    }

    @Test
    void noDocumentFoundIsAFailure() {
        var response = RetrievalSteps.retrieve(store, REPOSITORY, request(REPOSITORY, "1.9"));

        assertEquals(Status.FAILURE, response.getStatus());
        assertEquals(List.of(), response.getDocuments());
        assertEquals(List.of(ErrorCode.DOCUMENT_UNIQUE_ID_ERROR),
                response.getErrors().stream().map(ErrorInfo::getErrorCode).toList());
    }

    private void store(String uniqueId, String mimeType) {
        var documentEntry = new DocumentEntry();
        documentEntry.setUniqueId(uniqueId);
        documentEntry.setMimeType(mimeType);
        store.store(new Document(documentEntry, new DataHandler(new ByteArrayDataSource(
                uniqueId.getBytes(StandardCharsets.UTF_8), "application/octet-stream"))));
    }

    /** @param repositoryAndDocumentIds pairs of repository and document unique ID */
    private static RetrieveDocumentSet request(String... repositoryAndDocumentIds) {
        var request = new RetrieveDocumentSet();
        for (var i = 0; i < repositoryAndDocumentIds.length; i += 2) {
            var reference = new DocumentReference();
            reference.setRepositoryUniqueId(repositoryAndDocumentIds[i]);
            reference.setDocumentUniqueId(repositoryAndDocumentIds[i + 1]);
            request.getDocuments().add(reference);
        }
        return request;
    }

    private static List<String> documentUniqueIds(List<RetrievedDocument> documents) {
        return documents.stream().map(document -> document.getRequestData().getDocumentUniqueId()).toList();
    }
}
