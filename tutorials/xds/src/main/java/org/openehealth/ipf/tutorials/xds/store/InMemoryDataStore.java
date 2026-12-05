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
package org.openehealth.ipf.tutorials.xds.store;

import jakarta.activation.DataHandler;
import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.tutorials.xds.helper.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.helper.ContentUtils;
import org.openehealth.ipf.tutorials.xds.model.MetadataEntries;
import org.openehealth.ipf.tutorials.xds.model.MetadataUpdate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * A simple in-memory store, serving as the {@link MetadataStore} of the registry and the
 * {@link DocumentStore} of the repository at once, as this tutorial is both.
 *
 * @author Jens Riemschneider
 */
@Slf4j
public class InMemoryDataStore implements MetadataStore, DocumentStore {

    private final List<Object> entries = new ArrayList<>();
    private final Map<Index, Map<Object, List<Object>>> indexes = new EnumMap<>(Index.class);
    private final Map<String, StoredDocument> documents = new ConcurrentHashMap<>();

    /** The content of a document, and the MIME type it was submitted with. */
    private record StoredDocument(byte[] content, String mimeType) {
    }

    /**
     * Guards the metadata: a {@link #register register} holds it for writing, so that a search, holding
     * it for reading, sees all of an update or nothing of it.
     */
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public InMemoryDataStore() {
        Arrays.stream(Index.values()).forEach(index -> indexes.put(index, new HashMap<>()));
    }

    // ----- DocumentStore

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
        uniqueIds.forEach(uniqueId -> {
            if (documents.remove(uniqueId) != null) {
                log.info("Removed document: {}", uniqueId);
            }
        });
    }

    @Override
    public Optional<DataHandler> get(String uniqueId) {
        return Optional.ofNullable(documents.get(uniqueId))
                .map(stored -> new DataHandler(new ByteArrayDataSource(stored.content(), stored.mimeType())));
    }

    // ----- MetadataStore

    @Override
    public void register(MetadataUpdate update) {
        lock.writeLock().lock();
        try {
            // Check everything before changing anything, so that a bad update leaves the store as it was
            update.getEntries().stream()
                    .filter(entry -> !(entry instanceof XDSMetaClass || entry instanceof Association))
                    .findFirst()
                    .ifPresent(entry -> {
                        throw new IllegalArgumentException("Not a metadata entry: " + entry);
                    });
            var statusChanges = new IdentityHashMap<Object, AvailabilityStatus>();
            update.getStatusChanges().forEach((entryUuid, status) -> statusChanges.put(existing(entryUuid), status));
            var lastUpdateTimes = new IdentityHashMap<Folder, Timestamp>();
            update.getLastUpdateTimes().forEach((folderUuid, time) -> {
                if (!(existing(folderUuid) instanceof Folder folder)) {
                    throw new IllegalArgumentException("Not a folder: " + folderUuid);
                }
                lastUpdateTimes.put(folder, time);
            });

            update.getEntries().forEach(this::add);
            statusChanges.forEach(MetadataEntries::setStatus);
            lastUpdateTimes.forEach(Folder::setLastUpdateTime);
            log.info("Registered {} entries, changed the status of {} and touched {} folders",
                    update.getEntries().size(), statusChanges.size(), lastUpdateTimes.size());
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<Object> getEntries() {
        lock.readLock().lock();
        try {
            return List.copyOf(entries);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public List<Object> search(Map<Index, ? extends Collection<?>> keys, Predicate<Object> filter) {
        lock.readLock().lock();
        try {
            // the entries found in every index looked up; without a lookup, every entry is a candidate
            var candidates = keys.entrySet().stream()
                    .map(lookup -> indexed(lookup.getKey(), lookup.getValue()))
                    .reduce((found, alsoFound) -> {
                        found.retainAll(alsoFound);
                        return found;
                    });
            return entries.stream()
                    .filter(entry -> candidates.map(found -> found.contains(entry)).orElse(true))
                    .filter(filter)
                    .toList();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Adds a checked entry; the write lock must be held. */
    private void add(Object entry) {
        entries.add(entry);
        indexes.forEach((index, map) -> {
            var key = index.keyOf(entry);
            if (key != null) {
                map.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
            }
        });
        log.info("Stored: {}", entry);
    }

    /** @return the stored entry with the given UUID; the lock must be held */
    private Object existing(String entryUuid) {
        var found = indexes.get(Index.ENTRY_UUID).getOrDefault(entryUuid, List.of());
        if (found.isEmpty()) {
            throw new IllegalArgumentException("No entry with UUID " + entryUuid);
        }
        return found.get(0);
    }

    /** @return the entries found in the index under any of the keys; the lock must be held */
    private Set<Object> indexed(Index index, Collection<?> keys) {
        return keys.stream()
                .filter(Objects::nonNull)
                .flatMap(key -> indexes.get(index).getOrDefault(key, List.of()).stream())
                .collect(Collectors.toCollection(InMemoryDataStore::identitySet));
    }

    private static Set<Object> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }
}
