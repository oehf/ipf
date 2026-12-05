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
import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This store keeps the documents of the repository in memory.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
@Slf4j
public class InMemoryDocumentStore implements DocumentStore {

    private final Map<String, StoredDocument> documents = new ConcurrentHashMap<>();

    /** The content of a document, and the MIME type it was submitted with. */
    private record StoredDocument(byte[] content, String mimeType) {
    }

    @Override
    public boolean store(Document document) {
        var uniqueId = document.getDocumentEntry().getUniqueId();
        var mimeType = Objects.requireNonNullElse(document.getDocumentEntry().getMimeType(), "application/octet-stream");
        var content = ContentUtils.getContent(document.getContent(DataHandler.class));
        var added = documents.putIfAbsent(uniqueId, new StoredDocument(content, mimeType)) == null;
        log.info(added ? "Stored document: {}" : "Document already stored: {}", uniqueId);
        return added;
    }

    @Override
    public void remove(Collection<String> uniqueIds) {
        uniqueIds.stream()
                .filter(uniqueId -> documents.remove(uniqueId) != null)
                .forEach(uniqueId -> log.info("Removed document: {}", uniqueId));
    }

    @Override
    public Optional<DataHandler> get(String uniqueId) {
        return Optional.ofNullable(documents.get(uniqueId))
                .map(stored -> new DataHandler(new ByteArrayDataSource(stored.content(), stored.mimeType())));
    }
}
