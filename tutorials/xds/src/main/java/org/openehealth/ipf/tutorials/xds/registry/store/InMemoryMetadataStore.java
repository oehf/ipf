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
package org.openehealth.ipf.tutorials.xds.registry.store;

import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataUpdate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * This store keeps the metadata of the registry in memory. It keeps copies of what it is given and hands out copies of what
 * it holds, so that nothing outside can change a stored entry.
 *
 * @author Jens Riemschneider
 * @since 6.2
 */
@Slf4j
public class InMemoryMetadataStore implements MetadataStore {

    private final List<RegistryObject> entries = new ArrayList<>();
    private final Map<Index, Map<Object, List<RegistryObject>>> indexes = new EnumMap<>(Index.class);

    /**
     * Guards the metadata: a {@link #register register} holds it for writing, so that a search, holding
     * it for reading, sees all of an update or nothing of it.
     */
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public InMemoryMetadataStore() {
        Arrays.stream(Index.values()).forEach(index -> indexes.put(index, new HashMap<>()));
    }

    @Override
    public void register(MetadataUpdate update) {
        lock.writeLock().lock();
        try {
            // Check everything before changing anything, so that a bad update leaves the store as it was
            var statusChanges = new IdentityHashMap<RegistryObject, AvailabilityStatus>();
            update.getStatusChanges().forEach((entryUuid, status) -> statusChanges.put(existing(entryUuid), status));
            var lastUpdateTimes = new IdentityHashMap<Folder, Timestamp>();
            update.getLastUpdateTimes().forEach((folderUuid, time) -> {
                if (!(existing(folderUuid) instanceof Folder folder)) {
                    throw new IllegalArgumentException("Not a folder: " + folderUuid);
                }
                lastUpdateTimes.put(folder, time);
            });

            update.getEntries().stream().map(InMemoryMetadataStore::copyOf).forEach(this::add);
            statusChanges.forEach(RegistryObject::setAvailabilityStatus);
            lastUpdateTimes.forEach(Folder::setLastUpdateTime);
            log.info("Registered {} entries, changed the status of {} and touched {} folders",
                    update.getEntries().size(), statusChanges.size(), lastUpdateTimes.size());
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<RegistryObject> getEntries() {
        lock.readLock().lock();
        try {
            return entries.stream().map(InMemoryMetadataStore::copyOf).toList();
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public List<RegistryObject> search(Map<Index, ? extends Collection<?>> keys, Predicate<? super RegistryObject> filter) {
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
                    .map(InMemoryMetadataStore::copyOf)
                    .toList();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Adds a checked entry; the write lock must be held. */
    private void add(RegistryObject entry) {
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
    private RegistryObject existing(String entryUuid) {
        var found = indexes.get(Index.ENTRY_UUID).getOrDefault(entryUuid, List.of());
        if (found.isEmpty()) {
            throw new IllegalArgumentException("No entry with UUID " + entryUuid);
        }
        return found.get(0);
    }

    /** @return the entries found in the index under any of the keys; the lock must be held */
    private Set<RegistryObject> indexed(Index index, Collection<?> keys) {
        return keys.stream()
                .filter(Objects::nonNull)
                .flatMap(key -> indexes.get(index).getOrDefault(key, List.of()).stream())
                .collect(Collectors.toCollection(InMemoryMetadataStore::identitySet));
    }

    private static Set<RegistryObject> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * @return a deep copy of the entry that shares nothing with it, so that the store does not share its
     *         entries with the requests they came from or the responses they go to
     */
    @SuppressWarnings("unchecked")
    private static <T extends RegistryObject> T copyOf(T entry) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new ObjectOutputStream(bytes)) {
                out.writeObject(entry);
            }
            try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return (T) in.readObject();
            }
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Cannot copy " + entry, e);
        }
    }
}
