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
package org.openehealth.ipf.tutorials.xds.registry.store;

import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataUpdate;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries;

/**
 * A metadata store holds the metadata of the registry: document entries, folders, submission sets and
 * associations.
 * <p>
 * Metadata entries are {@link XDSMetaClass} instances (document entries, folders and submission sets)
 * and {@link Association}s, which share no common type -- hence {@code Object} in this interface. Each
 * entry is indexed by the attributes it has of those named by {@link Index}, so that searches need not
 * scan the whole store.
 * <p>
 * A store shares no entries with its callers: it keeps what it is given, and hands out what it holds, as
 * entries of its own, so that a stored entry changes only through {@link #register}.
 * <p>
 * The {@link #search search} takes its filter as a Java predicate, which only an in-memory store can
 * evaluate. A store backed by a database would need the search criteria as data instead, to translate
 * them into its own query language; that is beyond this tutorial.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public interface MetadataStore {

    /**
     * The attributes entries are indexed by. An entry without the attribute, or with no value for it, is
     * not in that index.
     */
    enum Index {
        ENTRY_UUID(MetadataEntries::entryUuidOf),
        UNIQUE_ID(entry -> entry instanceof XDSMetaClass meta ? meta.getUniqueId() : null),
        PATIENT_ID(entry -> entry instanceof XDSMetaClass meta ? meta.getPatientId() : null),
        SOURCE_UUID(entry -> entry instanceof Association association ? association.getSourceUuid() : null),
        TARGET_UUID(entry -> entry instanceof Association association ? association.getTargetUuid() : null);

        private final Function<Object, Object> keyOf;

        Index(Function<Object, Object> keyOf) {
            this.keyOf = keyOf;
        }

        /** @return the key of the entry in this index, or null if the entry is not in it */
        public Object keyOf(Object entry) {
            return keyOf.apply(entry);
        }
    }

    /**
     * Writes the changes of a submission, all or nothing: either every new entry is added and every change
     * to an existing entry applied, or the store remains as it was. A search sees the store either before
     * or after the update, never in between.
     *
     * @throws IllegalArgumentException if a new entry is not a metadata entry, or a change names an entry
     *                                  the store does not have; nothing is written then
     */
    void register(MetadataUpdate update);

    /**
     * Stores a single metadata entry, as an update of its own.
     *
     * @param entry a document entry, folder, submission set or association
     * @throws IllegalArgumentException if the entry is none of these
     */
    default void store(Object entry) {
        var update = new MetadataUpdate();
        update.add(entry);
        register(update);
    }

    /**
     * @return all metadata entries, in the order they were stored
     */
    List<Object> getEntries();

    /**
     * Searches the stored metadata entries.
     *
     * @param keys   for each index to look up, the keys an entry may have. An entry must be found in each of
     *               these indexes, under any of the keys given for it. An empty key collection therefore
     *               matches nothing.
     * @param filter the condition the entries found must satisfy
     * @return the matching entries, in the order they were stored
     */
    List<Object> search(Map<Index, ? extends Collection<?>> keys, Predicate<Object> filter);
}
