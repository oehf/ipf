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
package org.openehealth.ipf.tutorials.xds.repository;

import jakarta.activation.DataHandler;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.requests.DocumentReference;
import org.openehealth.ipf.commons.ihe.xds.core.requests.ProvideAndRegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RetrieveDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorInfo;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocument;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Severity;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.repository.store.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.repository.store.ContentUtils;
import org.openehealth.ipf.tutorials.xds.repository.store.DocumentStore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet.supportiveBuilderWith;

/**
 * This service is the document repository. It stores the documents of a Provide and Register Document Set
 * (ITI-41) and returns them for a Retrieve Document Set (ITI-43).
 * <p>
 * The repository holds documents only. It knows nothing of the registry's metadata: whether a submission
 * is acceptable as far as the registry is concerned is for the registry to decide, when the repository
 * registers the submission there.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
@Slf4j
public class RepositoryService {

    /** The unique ID of the repository of this tutorial. */
    public static final String DEFAULT_REPOSITORY_UNIQUE_ID = "1.19.6.24.109.42.1";

    /** The documents of the repository. */
    @Getter @Setter
    private DocumentStore documentStore;

    /**
     * The unique ID of this repository. It is set on the document entries the repository registers, and a
     * retrieval naming another repository is answered with an error.
     */
    @Getter @Setter
    private String repositoryUniqueId = DEFAULT_REPOSITORY_UNIQUE_ID;

    /**
     * The result of the repository processing a Provide and Register Document Set.
     *
     * @param registration     the Register Document Set to send to the registry
     * @param storedDocuments  the unique IDs of the documents this submission added to the repository, to be
     *                         {@link #remove removed} again if the registry rejects it
     */
    public record Provided(RegisterDocumentSet registration, List<String> storedDocuments) {
    }

    /**
     * Stores the documents of a Provide and Register Document Set, and prepares the registration of its
     * metadata.
     * <p>
     * The documents are stored before the registry has seen the submission: a document without metadata
     * is invisible, while metadata pointing to a missing document would break retrieval. A document whose
     * unique ID is stored already is not stored again; the registry decides whether the submission is the
     * same document submitted again, or a conflicting one.
     * <p>
     * Two submissions of the same document at the same time are not coordinated. Only the first one
     * stores the document, so if the registry rejects the first one and accepts the second, the document
     * is removed although the second submission registered it. This tutorial accepts that for simplicity,
     * like the registry does for concurrent registrations.
     *
     * @throws XDSMetaDataException with {@link ValidationMessage#INCORRECT_HASH} or
     *                              {@link ValidationMessage#INCORRECT_SIZE} if a document entry states a
     *                              hash or size its document does not have; nothing is stored then
     */
    public Provided provide(ProvideAndRegisterDocumentSet request) {
        var documents = request.getDocuments();
        // The content arrives as a stream, which the first reader would consume
        documents.forEach(RepositoryService::makeContentReReadable);
        documents.forEach(RepositoryService::checkHashAndSize);

        // Each document is recorded as soon as it is stored, so that a failure takes out the ones before it
        var stored = new ArrayList<String>();
        try {
            documents.stream()
                .filter(documentStore::store)
                .map(document -> document.getDocumentEntry().getUniqueId())
                .forEach(stored::add);
        } catch (RuntimeException e) {
            remove(stored);
            throw e;
        }
        documents.forEach(this::updateWithRepositoryData);

        var registration = supportiveBuilderWith(request.getSubmissionSet())
                .withDocuments(documents.stream().map(Document::getDocumentEntry).toList())
                .withFolders(request.getFolders())
                .withAssociations(request.getAssociations())
                .build();
        return new Provided(registration, List.copyOf(stored));
    }

    /**
     * Removes documents again, such as those of a submission the registry rejected.
     */
    public void remove(Collection<String> uniqueIds) {
        documentStore.remove(uniqueIds);
    }

    /**
     * Answers a Retrieve Document Set. Each requested document is answered on its own (ITI TF-2: 3.43.4.2.3):
     * a document this repository has is returned, and any other is reported as an error in the response.
     * The error is {@code XDSUnknownRepositoryId} if the request names another repository, and
     * {@code XDSDocumentUniqueIdError} if this repository does not have the document. The response is a success if
     * every document was found, a partial success if some were, and a failure if none was.
     */
    public RetrievedDocumentSet retrieve(RetrieveDocumentSet request) {
        var documents = new ArrayList<RetrievedDocument>();
        var errors = new ArrayList<ErrorInfo>();
        request.getDocuments().forEach(reference -> {
            if (!repositoryUniqueId.equals(reference.getRepositoryUniqueId())) {
                errors.add(error(ValidationMessage.UNKNOWN_REPOSITORY_ID, reference.getRepositoryUniqueId(), reference));
                return;
            }
            documentStore.get(reference.getDocumentUniqueId()).ifPresentOrElse(
                dataHandler -> documents.add(
                    new RetrievedDocument(dataHandler, reference, null, null, dataHandler.getContentType())),
                () -> errors.add(error(ValidationMessage.DOCUMENT_NOT_FOUND_ERROR, reference.getDocumentUniqueId(), reference)));
        });
        var response = new RetrievedDocumentSet(statusOf(documents, errors), documents);
        response.getErrors().addAll(errors);
        return response;
    }

    /** Success if every document was found, a partial success if some were, a failure if none was. */
    private static Status statusOf(List<RetrievedDocument> documents, List<ErrorInfo> errors) {
        if (errors.isEmpty()) {
            return Status.SUCCESS;
        }
        if (documents.isEmpty()) {
            return Status.FAILURE;
        }
        return Status.PARTIAL_SUCCESS;
    }

    /**
     * Checks the hash and size the entry of a document states against its content. Both are optional in a
     * Provide and Register; a value the submitter left out is filled in by the repository instead.
     */
    static void checkHashAndSize(Document document) {
        var documentEntry = document.getDocumentEntry();
        var dataHandler = document.getContent(DataHandler.class);
        if (documentEntry.getHash() != null && !documentEntry.getHash().equalsIgnoreCase(ContentUtils.sha1(dataHandler))) {
            throw new XDSMetaDataException(ValidationMessage.INCORRECT_HASH);
        }
        if (documentEntry.getSize() != null && documentEntry.getSize() != ContentUtils.size(dataHandler)) {
            throw new XDSMetaDataException(ValidationMessage.INCORRECT_SIZE);
        }
    }

    /** Reads the content of a document into memory, so that it can be read more than once. */
    private static void makeContentReReadable(Document document) {
        var dataHandler = document.getContent(DataHandler.class);
        var content = ContentUtils.getContent(dataHandler);
        document.setContent(DataHandler.class,
                new DataHandler(new ByteArrayDataSource(content, dataHandler.getContentType())));
    }

    /** Sets the metadata the repository is responsible for on the entry of a document. */
    private void updateWithRepositoryData(Document document) {
        var documentEntry = document.getDocumentEntry();
        var dataHandler = document.getContent(DataHandler.class);
        documentEntry.setHash(ContentUtils.sha1(dataHandler));
        documentEntry.setSize(ContentUtils.size(dataHandler));
        documentEntry.setRepositoryUniqueId(repositoryUniqueId);
    }

    private static ErrorInfo error(ValidationMessage message, String value, DocumentReference reference) {
        return new ErrorInfo(message.getErrorCode(), String.format(message.getText(), value), Severity.ERROR,
                reference.getDocumentUniqueId(), null);
    }
}
