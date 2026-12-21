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
package org.openehealth.ipf.tutorials.xds.registry.search;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Associations;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentRelationship;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.tutorials.xds.registry.store.InMemoryMetadataStore;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_FOLDER;

/**
 * A search on a store and a context of its own, without a registry or a route around it. The context
 * is a plain record here, which is all a search needs: something to read its parameters from and
 * something to collect into.
 *
 * @author Christian Ohr
 */
class SearchTest {

    /** What the searches read from and collect into. */
    private record Context(List<String> uuids, List<Object> found) {
        Context(List<String> uuids) {
            this(uuids, new ArrayList<>());
        }
    }

    private final InMemoryMetadataStore store = new InMemoryMetadataStore();

    @BeforeEach
    void fillStore() {
        var first = documentEntry("urn:uuid:1", AvailabilityStatus.APPROVED);
        var third = documentEntry("urn:uuid:3", AvailabilityStatus.APPROVED);
        var folder = approved(new Folder(), "urn:uuid:folder");
        var submissionSet = approved(new SubmissionSet(), "urn:uuid:set");
        List.of(first, documentEntry("urn:uuid:2", AvailabilityStatus.DEPRECATED), third, folder, submissionSet)
                .forEach(store::store);
        Associations.folderMembership(submissionSet, folder, first).toList().forEach(this::storeApproved);
        storeApproved(Associations.relationship(DocumentRelationship.APPEND, third, first));
    }

    @Test
    void anIndexFindsTheCandidatesAndAFilterNarrowsThemDown() {
        var context = new Context(List.of("urn:uuid:1", "urn:uuid:2"));

        search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids).havingStatus(AvailabilityStatus.APPROVED).into(Context::found)
                .accept(context);

        assertEquals(List.of("urn:uuid:1"), entryUuids(context.found()));
    }

    /** Several searches may collect into the same collection, and none adds what is already there. */
    @Test
    void resultsAlreadyCollectedAreNotAddedAgain() {
        var context = new Context(List.of("urn:uuid:1", "urn:uuid:3"));
        var findDocuments = search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids).into(Context::found);

        findDocuments.accept(context);
        findDocuments.accept(context);

        assertEquals(2, context.found().size());
    }

    /** A null parameter leaves its index unused, an empty one matches nothing. */
    @Test
    void aNullParameterConstrainsNothingAndAnEmptyOneMatchesNothing() {
        var all = new Context(null);
        search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids).into(Context::found).accept(all);
        assertEquals(3, all.found().size());

        var none = new Context(List.of());
        search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids).into(Context::found).accept(none);
        assertTrue(none.found().isEmpty());
    }

    @Test
    void associationsCollectTheirSourceUuids() {
        var context = new Context(List.of("urn:uuid:1"));

        search(FOR_ASSOCIATION_SOURCE).havingMember().byTargetUuids(Context::uuids).into(Context::found).accept(context);

        assertEquals(List.of("urn:uuid:folder"), context.found());
    }

    /** A filter on attributes the searched entries do not have is a mistake found when building the search. */
    @Test
    void aFilterForAnotherKindOfEntryIsRefusedWhenBuilt() {
        assertThrows(IllegalArgumentException.class, () -> search(FOR_FOLDER).havingMember());
        assertThrows(IllegalArgumentException.class, () -> search(FOR_DOCUMENT_ENTRY).byTargetUuids(Context::uuids));
    }

    @Test
    void anIndexUsedTwiceIsRefusedWhenBuilt() {
        assertThrows(IllegalStateException.class, () -> search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids).byUuids(Context::uuids));
    }

    @Test
    void aSearchThatDoesNotSayWhereItsResultsGoFails() {
        var search = search(FOR_DOCUMENT_ENTRY).byUuids(Context::uuids);
        assertThrows(IllegalStateException.class, () -> search.accept(new Context(List.of("urn:uuid:1"))));
    }

    private <E extends RegistryObject, R> Search<Context, E, R> search(SearchResult<E, R> result) {
        return Search.search(result, store);
    }

    private static DocumentEntry documentEntry(String entryUuid, AvailabilityStatus status) {
        var entry = new DocumentEntry();
        entry.setEntryUuid(entryUuid);
        entry.setAvailabilityStatus(status);
        return entry;
    }

    private static <T extends RegistryObject> T approved(T entry, String entryUuid) {
        entry.setEntryUuid(entryUuid);
        entry.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        return entry;
    }

    private void storeApproved(RegistryObject entry) {
        entry.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        store.store(entry);
    }

    private static List<String> entryUuids(List<Object> entries) {
        return entries.stream().map(entry -> ((RegistryObject) entry).getEntryUuid()).toList();
    }
}
