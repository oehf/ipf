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

import org.openehealth.ipf.commons.ihe.xds.core.requests.DocumentReference;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RetrieveDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorInfo;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocument;
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Severity;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.tutorials.xds.store.DocumentStore;

import java.util.ArrayList;

/**
 * The steps a repository takes on a Retrieve Document Set.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public final class RetrievalSteps {

    private RetrievalSteps() {
    }

    /**
     * Answers a Retrieve Document Set. Each requested document is answered on its own (ITI TF-2: 3.43.4.2.3):
     * a document this repository has is returned, and any other is reported as an error in the response
     * -- {@code XDSUnknownRepositoryId} if the request names another repository,
     * {@code XDSDocumentUniqueIdError} if this repository does not have it. The response is a success if
     * every document was found, a partial success if some were, and a failure if none was.
     *
     * @param store              the documents of this repository
     * @param repositoryUniqueId the unique ID of this repository
     * @param request            the documents requested
     * @return the response to the request
     */
    public static RetrievedDocumentSet retrieve(DocumentStore store, String repositoryUniqueId,
                                                RetrieveDocumentSet request) {
        var documents = new ArrayList<RetrievedDocument>();
        var errors = new ArrayList<ErrorInfo>();
        for (var reference : request.getDocuments()) {
            if (!repositoryUniqueId.equals(reference.getRepositoryUniqueId())) {
                errors.add(error(ValidationMessage.UNKNOWN_REPOSITORY_ID, reference.getRepositoryUniqueId(), reference));
                continue;
            }
            store.get(reference.getDocumentUniqueId()).ifPresentOrElse(
                    dataHandler -> documents.add(
                            new RetrievedDocument(dataHandler, reference, null, null, dataHandler.getContentType())),
                    () -> errors.add(error(ValidationMessage.DOCUMENT_NOT_FOUND_ERROR, reference.getDocumentUniqueId(), reference)));
        }
        var status = errors.isEmpty() ? Status.SUCCESS : documents.isEmpty() ? Status.FAILURE : Status.PARTIAL_SUCCESS;
        var response = new RetrievedDocumentSet(status, documents);
        response.getErrors().addAll(errors);
        return response;
    }

    private static ErrorInfo error(ValidationMessage message, String value, DocumentReference reference) {
        return new ErrorInfo(message.getErrorCode(), String.format(message.getText(), value), Severity.ERROR,
                reference.getDocumentUniqueId(), null);
    }
}
