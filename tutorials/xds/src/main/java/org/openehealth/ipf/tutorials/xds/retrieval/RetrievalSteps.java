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
import org.openehealth.ipf.commons.ihe.xds.core.responses.RetrievedDocument;
import org.openehealth.ipf.tutorials.xds.store.DocumentStore;

import java.util.function.Function;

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
     * Looks up a requested document in the given store.
     *
     * @return a function from a document requested by a Retrieve Document Set to the document, ready to be
     *         returned to the requestor. It throws an {@link IllegalArgumentException} if the store has no
     *         document with the referenced unique ID.
     */
    public static Function<DocumentReference, RetrievedDocument> retrieveFrom(DocumentStore store) {
        return reference -> new RetrievedDocument(
                store.get(reference.getDocumentUniqueId()), reference, null, null, "text/plain");
    }
}
