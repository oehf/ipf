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
package org.openehealth.ipf.tutorials.xds.repository.store;

import jakarta.activation.DataHandler;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;

import java.util.Collection;
import java.util.Optional;

/**
 * A document store holds the documents of the repository, by the unique ID of their document entry.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public interface DocumentStore {

    /**
     * Stores the content of a document, with the MIME type its entry states, for later retrieval by its
     * unique ID, unless a document with that
     * unique ID is stored already. A document is never overwritten: a resubmission either has the same
     * content, or is rejected by the registry, and must not have replaced the original in the meantime.
     *
     * @return whether the document was added, i.e. no document with its unique ID was stored before
     */
    boolean store(Document document);

    /**
     * Removes documents, such as those of a submission the registry rejected. Unique IDs not in the store
     * are ignored.
     */
    void remove(Collection<String> uniqueIds);

    /**
     * @param uniqueId the unique ID of the document
     * @return a {@link DataHandler} to access the document, whose content type is the MIME type the
     *         document was stored with, or nothing if no document with that unique ID is stored
     */
    Optional<DataHandler> get(String uniqueId);
}
