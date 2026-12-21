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
package org.openehealth.ipf.tutorials.xds.repository;

import jakarta.activation.DataHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.DocumentReference;
import org.openehealth.ipf.commons.ihe.xds.core.requests.ProvideAndRegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RetrieveDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorCode;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorInfo;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocument;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.repository.store.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.repository.store.ContentUtils;
import org.openehealth.ipf.tutorials.xds.repository.store.InMemoryDocumentStore;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The repository without a route around it: what it stores of a Provide and Register, what it registers,
 * and how it answers a Retrieve.
 *
 * @author Christian Ohr
 */
class RepositoryServiceTest {

    private static final String REPOSITORY = "1.2.3.repository";

    private final InMemoryDocumentStore store = new InMemoryDocumentStore();
    private final RepositoryService repository = new RepositoryService();

    @BeforeEach
    void setUp() {
        repository.setDocumentStore(store);
        repository.setRepositoryUniqueId(REPOSITORY);
    }

    // --- Provide and Register

    /**
     * The repository stores the documents and fills in what it is responsible for, and the content survives
     * being read for it.
     */
    @Test
    void theDocumentsAreStoredAndTheirEntriesCompleted() {
        var provide = provide();
        var documentEntry = provide.getDocuments().get(0).getDocumentEntry();
        var expected = ContentUtils.getContent(SampleData.createDataHandler());

        var provided = repository.provide(provide);

        assertEquals(List.of(documentEntry.getUniqueId()), provided.storedDocuments());
        assertEquals(ContentUtils.sha1(SampleData.createDataHandler()), documentEntry.getHash());
        assertEquals((long) expected.length, documentEntry.getSize());
        assertEquals(REPOSITORY, documentEntry.getRepositoryUniqueId());
        assertArrayEquals(expected, ContentUtils.getContent(store.get(documentEntry.getUniqueId()).orElseThrow()));
        // what goes to the registry is the metadata of the submission
        assertEquals(List.of(documentEntry), provided.registration().getDocumentEntries());
        assertEquals(provide.getSubmissionSet(), provided.registration().getSubmissionSet());
        assertTrue(provided.registration().getAssociations().containsAll(provide.getAssociations()));
    }

    @Test
    void aStatedHashOrSizeMustMatchTheContent() {
        var provide = SampleData.createProvideAndRegisterDocumentSet();
        var documentEntry = provide.getDocuments().get(0).getDocumentEntry();
        documentEntry.setHash(ContentUtils.sha1(SampleData.createDataHandler()).toUpperCase());
        documentEntry.setSize(ContentUtils.size(SampleData.createDataHandler()) + 1);
        assertRejected(ValidationMessage.INCORRECT_SIZE, provide);

        documentEntry.setHash("0".repeat(40));
        assertRejected(ValidationMessage.INCORRECT_HASH, provide);
        // nothing was stored
        assertTrue(store.get(documentEntry.getUniqueId()).isEmpty());
    }

    /**
     * A document whose unique ID is stored already is neither overwritten nor counted as stored by this
     * submission, so that removing the documents of a rejected submission leaves it alone.
     */
    @Test
    void onlyTheDocumentsASubmissionAddedAreRemoved() {
        var earlier = provide();
        var original = earlier.getDocuments().get(0).getDocumentEntry();
        repository.provide(earlier);
        var originalContent = ContentUtils.getContent(store.get(original.getUniqueId()).orElseThrow());

        var later = provide();
        later.getDocuments().get(0).setContent(DataHandler.class, dataHandler("other content"));
        var added = new Document(SampleData.createDocumentEntry(original.getPatientId()), SampleData.createDataHandler());
        added.getDocumentEntry().setUniqueId("1.2.3.added");
        added.getDocumentEntry().setHash(null);
        added.getDocumentEntry().setSize(null);
        later.getDocuments().add(added);

        var provided = repository.provide(later);
        assertEquals(List.of("1.2.3.added"), provided.storedDocuments());

        repository.remove(provided.storedDocuments());
        assertArrayEquals(originalContent, ContentUtils.getContent(store.get(original.getUniqueId()).orElseThrow()));
        assertTrue(store.get("1.2.3.added").isEmpty());
    }

    /** A document that cannot be stored takes out the documents of the same submission stored before it. */
    @Test
    void aFailureToStoreRemovesTheDocumentsStoredBefore() {
        var failingStore = new InMemoryDocumentStore() {
            @Override
            public boolean store(Document document) {
                if ("1.2.3.failing".equals(document.getDocumentEntry().getUniqueId())) {
                    throw new IllegalStateException("Cannot store the document");
                }
                return super.store(document);
            }
        };
        repository.setDocumentStore(failingStore);
        var provide = provide();
        var stored = provide.getDocuments().get(0).getDocumentEntry();
        var failing = new Document(SampleData.createDocumentEntry(stored.getPatientId()), SampleData.createDataHandler());
        failing.getDocumentEntry().setUniqueId("1.2.3.failing");
        failing.getDocumentEntry().setHash(null);
        failing.getDocumentEntry().setSize(null);
        provide.getDocuments().add(failing);

        assertThrows(IllegalStateException.class, () -> repository.provide(provide));
        assertTrue(failingStore.get(stored.getUniqueId()).isEmpty());
    }

    // --- Retrieve

    @Test
    void allDocumentsFoundIsASuccess() {
        store("1.1", "text/xml");
        store("1.2", "application/pdf");

        var response = repository.retrieve(request(REPOSITORY, "1.1", REPOSITORY, "1.2"));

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

        var response = repository.retrieve(request(REPOSITORY, "1.1", REPOSITORY, "1.9", "9.9.other", "1.1"));

        assertEquals(Status.PARTIAL_SUCCESS, response.getStatus());
        assertEquals(List.of("1.1"), documentUniqueIds(response.getDocuments()));
        assertEquals(List.of(ErrorCode.DOCUMENT_UNIQUE_ID_ERROR, ErrorCode.UNKNOWN_REPOSITORY_ID),
                response.getErrors().stream().map(ErrorInfo::getErrorCode).toList());
        assertEquals(List.of("1.9", "1.1"), response.getErrors().stream().map(ErrorInfo::getLocation).toList());
    }

    @Test
    void noDocumentFoundIsAFailure() {
        var response = repository.retrieve(request(REPOSITORY, "1.9"));

        assertEquals(Status.FAILURE, response.getStatus());
        assertEquals(List.of(), response.getDocuments());
        assertEquals(List.of(ErrorCode.DOCUMENT_UNIQUE_ID_ERROR),
                response.getErrors().stream().map(ErrorInfo::getErrorCode).toList());
    }

    /** @return the sample submission, without the hash and size it states, which do not fit its content */
    private static ProvideAndRegisterDocumentSet provide() {
        var provide = SampleData.createProvideAndRegisterDocumentSet();
        provide.getDocuments().forEach(document -> {
            document.getDocumentEntry().setHash(null);
            document.getDocumentEntry().setSize(null);
        });
        return provide;
    }

    private void assertRejected(ValidationMessage expected, ProvideAndRegisterDocumentSet provide) {
        var exception = assertThrows(XDSMetaDataException.class, () -> repository.provide(provide));
        assertEquals(expected, exception.getValidationMessage());
    }

    private void store(String uniqueId, String mimeType) {
        var documentEntry = new DocumentEntry();
        documentEntry.setUniqueId(uniqueId);
        documentEntry.setMimeType(mimeType);
        store.store(new Document(documentEntry, dataHandler(uniqueId)));
    }

    private static DataHandler dataHandler(String content) {
        return new DataHandler(new ByteArrayDataSource(content.getBytes(StandardCharsets.UTF_8), "application/octet-stream"));
    }

    /** @param repositoryAndDocumentIds pairs of repository and document unique ID */
    private static RetrieveDocumentSet request(String... repositoryAndDocumentIds) {
        var request = new RetrieveDocumentSet();
        IntStream.range(0, repositoryAndDocumentIds.length / 2)
                .mapToObj(pair -> reference(repositoryAndDocumentIds[2 * pair], repositoryAndDocumentIds[2 * pair + 1]))
                .forEach(request.getDocuments()::add);
        return request;
    }

    private static DocumentReference reference(String repositoryUniqueId, String documentUniqueId) {
        var reference = new DocumentReference();
        reference.setRepositoryUniqueId(repositoryUniqueId);
        reference.setDocumentUniqueId(documentUniqueId);
        return reference;
    }

    private static List<String> documentUniqueIds(List<RetrievedDocument> documents) {
        return documents.stream().map(document -> document.getRequestData().getDocumentUniqueId()).toList();
    }
}
