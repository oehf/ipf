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
package org.openehealth.ipf.tutorials.xds.registry;

import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataUpdate;
import org.openehealth.ipf.tutorials.xds.registry.store.MetadataStore;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries.entryUuidOf;
import static org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries.setStatus;

/**
 * This view of the registry is what the searches of a registration run against.
 * <p>
 * A submission is written to the {@link MetadataStore} only at its very end, all or nothing. Until then,
 * the store knows nothing of it. But registering a submission involves searches that must also find the
 * submission's own entries: a submission may replace a document and append to it in the same request, and
 * the replacement must then deprecate that addendum as well; or it may put a registered document into a
 * folder it creates, and the replacement must then join that folder. Searching the store alone would miss
 * both.
 * <p>
 * So the {@code RegistryService} searches this view instead. It answers as the registry will look once the
 * submission is registered:
 * <ul>
 *     <li>the registered entries, with the changes the submission makes to them -- a document it deprecates
 *     is found deprecated -- and</li>
 *     <li>the entries the submission adds.</li>
 * </ul>
 * Nothing is written through the view. A change to a registered entry goes into the submission's
 * {@link MetadataUpdate}, which the store applies at the end; the registered entries the view returns are
 * copies, so changing them changes nothing. An entry the submission adds, on the other hand, is returned as
 * itself, and changing it changes what will be registered. {@link #isPending} tells which of the two an
 * entry is.
 *
 * @author Christian Ohr
 * @since 6.2
 */
class PendingMetadataView implements MetadataStore {

    private final MetadataStore store;
    private final MetadataUpdate update;

    PendingMetadataView(MetadataStore store, MetadataUpdate update) {
        this.store = store;
        this.update = update;
    }

    @Override
    public List<Object> search(Map<Index, ? extends Collection<?>> keys, Predicate<Object> filter) {
        var registered = store.search(keys, entry -> true).stream().map(this::withPendingChanges);
        var pending = update.getEntries().stream().filter(entry -> isIndexed(entry, keys));
        return Stream.concat(registered, pending).filter(filter).toList();
    }

    @Override
    public List<Object> getEntries() {
        return Stream.concat(
            store.getEntries().stream().map(this::withPendingChanges), update.getEntries().stream())
                .toList();
    }

    /** @throws UnsupportedOperationException always: the view is written through its update */
    @Override
    public void register(MetadataUpdate update) {
        throw new UnsupportedOperationException("The pending view of a submission is read-only");
    }

    /** @return whether the entry is one the submission adds, rather than a registered one */
    boolean isPending(Object entry) {
        return update.getEntries().stream().anyMatch(pending -> pending == entry);
    }

    private Object withPendingChanges(Object registered) {
        var entryUuid = entryUuidOf(registered);
        var status = update.getStatusChanges().get(entryUuid);
        if (status != null) {
            setStatus(registered, status);
        }
        var lastUpdateTime = update.getLastUpdateTimes().get(entryUuid);
        if (lastUpdateTime != null && registered instanceof Folder folder) {
            folder.setLastUpdateTime(lastUpdateTime);
        }
        return registered;
    }

    /** Whether the store would find the entry under the given keys: in every index, under any key. */
    private static boolean isIndexed(Object entry, Map<Index, ? extends Collection<?>> keys) {
        return keys.entrySet().stream().allMatch(lookup -> {
            var key = lookup.getKey().keyOf(entry);
            return key != null && lookup.getValue().contains(key);
        });
    }
}
