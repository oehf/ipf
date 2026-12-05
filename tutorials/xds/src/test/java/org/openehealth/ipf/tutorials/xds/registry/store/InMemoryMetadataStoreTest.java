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

import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataUpdate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The all-or-nothing write of {@link InMemoryMetadataStore#register}.
 *
 * @author Christian Ohr
 */
class InMemoryMetadataStoreTest {

    private final InMemoryMetadataStore store = new InMemoryMetadataStore();

    @Test
    void anUpdateIsWrittenAsAWhole() {
        var stored = documentEntry("urn:uuid:stored");
        var folder = folder("urn:uuid:folder");
        store.store(stored);
        store.store(folder);

        var update = new MetadataUpdate();
        var added = documentEntry("urn:uuid:added");
        update.add(added);
        update.changeStatus("urn:uuid:stored", AvailabilityStatus.DEPRECATED);
        update.touch("urn:uuid:folder", Timestamp.now());
        store.register(update);

        var entries = store.getEntries();
        assertEquals(List.of("urn:uuid:stored", "urn:uuid:folder", "urn:uuid:added"),
                entries.stream().map(MetadataEntries::entryUuidOf).toList());
        assertEquals(AvailabilityStatus.DEPRECATED, ((DocumentEntry) entries.get(0)).getAvailabilityStatus());
        assertNotNull(((Folder) entries.get(1)).getLastUpdateTime());
    }

    /** One bad change anywhere in an update, and nothing of it is written. */
    @Test
    void anUpdateWithABadChangeIsNotWrittenAtAll() {
        var stored = documentEntry("urn:uuid:stored");
        store.store(stored);

        var update = new MetadataUpdate();
        update.add(documentEntry("urn:uuid:added"));
        update.changeStatus("urn:uuid:stored", AvailabilityStatus.DEPRECATED);
        update.changeStatus("urn:uuid:unknown", AvailabilityStatus.DEPRECATED);

        assertThrows(IllegalArgumentException.class, () -> store.register(update));
        assertEquals(List.of(stored), store.getEntries());
        assertEquals(AvailabilityStatus.APPROVED, ((DocumentEntry) store.getEntries().get(0)).getAvailabilityStatus());
    }

    /** What goes in and what comes out are copies: a stored entry changes only by an update. */
    @Test
    void storedEntriesAreNotShared() {
        var submitted = documentEntry("urn:uuid:stored");
        store.store(submitted);

        submitted.setAvailabilityStatus(AvailabilityStatus.DEPRECATED);
        var found = (DocumentEntry) store.search(Map.of(), entry -> true).get(0);
        assertEquals(AvailabilityStatus.APPROVED, found.getAvailabilityStatus());

        found.setAvailabilityStatus(AvailabilityStatus.DEPRECATED);
        assertEquals(AvailabilityStatus.APPROVED, ((DocumentEntry) store.getEntries().get(0)).getAvailabilityStatus());
    }

    @Test
    void onlyAFolderCanBeTouched() {
        var stored = documentEntry("urn:uuid:stored");
        store.store(stored);

        var update = new MetadataUpdate();
        update.add(documentEntry("urn:uuid:added"));
        update.touch("urn:uuid:stored", Timestamp.now());

        assertThrows(IllegalArgumentException.class, () -> store.register(update));
        assertEquals(List.of(stored), store.getEntries());
    }

    @Test
    void anEntryThatIsNoMetadataIsRefused() {
        var update = new MetadataUpdate();
        update.add(documentEntry("urn:uuid:added"));
        update.add("not an entry");

        assertThrows(IllegalArgumentException.class, () -> store.register(update));
        assertEquals(List.of(), store.getEntries());
    }

    private static DocumentEntry documentEntry(String entryUuid) {
        var entry = new DocumentEntry();
        entry.setEntryUuid(entryUuid);
        entry.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        return entry;
    }

    private static Folder folder(String entryUuid) {
        var folder = new Folder();
        folder.setEntryUuid(entryUuid);
        assertNull(folder.getLastUpdateTime());
        return folder;
    }
}
