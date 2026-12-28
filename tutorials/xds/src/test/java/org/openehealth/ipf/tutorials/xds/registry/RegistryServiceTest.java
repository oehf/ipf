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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.core.URN;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.XdsRuntimeException;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssigningAuthority;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationLabel;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Associations;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentRelationship;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorCode;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.model.MetadataUpdate;
import org.openehealth.ipf.tutorials.xds.registry.patient.DemoKnownPatients;
import org.openehealth.ipf.tutorials.xds.registry.store.InMemoryMetadataStore;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The registry's side of a Register Document Set, without a route around it.
 *
 * @author Christian Ohr
 */
class RegistryServiceTest {

    private static final AtomicLong OIDS = new AtomicLong();

    private final InMemoryMetadataStore store = new InMemoryMetadataStore();
    private final RegistryService registry = new RegistryService();

    @BeforeEach
    void setUp() {
        registry.setMetadataStore(store);
    }

    /**
     * Every entry is registered approved and under a {@code urn:uuid:} entry UUID, and the associations of
     * the submission follow the symbolic UUIDs to the ones assigned. A new folder gets an update time.
     */
    @Test
    void aSubmissionIsRegisteredWithItsUuidsResolved() {
        var register = SampleData.createRegisterDocumentSet();
        var folder = register.getFolders().get(0);
        folder.setLastUpdateTime((String) null);

        assertEquals(Status.SUCCESS, registry.register(register).getStatus());

        assertEquals(1 + 1 + 1 + 4, store.getEntries().size());
        var entryUuids = Set.of(register.getSubmissionSet().getEntryUuid(), folder.getEntryUuid(),
                register.getDocumentEntries().get(0).getEntryUuid());
        entryUuids.forEach(entryUuid -> assertTrue(entryUuid.startsWith(URN.UUID_PREFIX), entryUuid));
        register.getAssociations().forEach(association -> {
            assertEquals(AvailabilityStatus.APPROVED, association.getAvailabilityStatus());
            assertTrue(entryUuids.contains(association.getSourceUuid()), association.toString());
        });
        assertEquals(AvailabilityStatus.APPROVED, register.getDocumentEntries().get(0).getAvailabilityStatus());
        assertNotNull(folder.getLastUpdateTime());
    }

    @Test
    void aSubmissionForAnUnknownPatientIsRejected() {
        var knownPatients = new DemoKnownPatients();
        knownPatients.setUnknownPatientIds(Set.of("unknown^^^&1.3&ISO"));
        registry.setKnownPatients(knownPatients);
        var register = SampleData.createRegisterDocumentSet();
        register.getSubmissionSet().getPatientId().setId("unknown");

        assertRejected(ValidationMessage.UNKNOWN_PATIENT_ID, register);
        assertTrue(store.getEntries().isEmpty());
    }

    /** A patient ID is unknown only in the domain of its assigning authority. */
    @Test
    void theSamePatientIdInAnotherDomainIsKnown() {
        var knownPatients = new DemoKnownPatients();
        knownPatients.setUnknownPatientIds(Set.of("unknown^^^&1.3&ISO"));

        assertTrue(knownPatients.isKnown(new Identifiable("unknown", new AssigningAuthority("1.2.3", "ISO"))));
        assertFalse(knownPatients.isKnown(new Identifiable("unknown", new AssigningAuthority("1.3", "ISO"))));
    }

    /**
     * A unique ID identifies one entry across submission sets, folders and document entries, and the
     * registry takes it only once. The exception is a registered document, which may be submitted again if
     * it is identical. One that differs gets the more specific error. A rejected submission writes nothing.
     */
    @Test
    void uniqueIdsAndEntryUuidsAlreadyInTheRegistryAreRejected() {
        var first = SampleData.createRegisterDocumentSet();
        var registered = first.getDocumentEntries().get(0);
        registered.setHash("ABCDEF0123456789ABCDEF0123456789ABCDEF01");
        registered.setSize(100L);
        registry.register(first);
        var registeredCount = store.getEntries().size();

        // a submission set or folder may not take a registered unique ID
        var second = fresh(SampleData.createRegisterDocumentSet());
        second.getFolders().get(0).setUniqueId(registered.getUniqueId());
        assertDuplicate(second);

        // nor may a document entry that differs from the registered document
        second = fresh(SampleData.createRegisterDocumentSet());
        second.getDocumentEntries().get(0).setUniqueId(registered.getUniqueId());
        second.getDocumentEntries().get(0).setHash(registered.getHash());
        second.getDocumentEntries().get(0).setSize(101L);
        assertRejected(ValidationMessage.DIFFERENT_SIZE_IN_RESUBMISSION, second);
        second.getDocumentEntries().get(0).setHash("0".repeat(40));
        assertRejected(ValidationMessage.DIFFERENT_HASH_CODE_IN_RESUBMISSION, second);

        // and an entry UUID the client assigned must be new
        second = fresh(SampleData.createRegisterDocumentSet());
        second.getAssociations().get(0).setEntryUuid(first.getAssociations().get(0).getEntryUuid());
        assertDuplicate(second);

        assertEquals(registeredCount, store.getEntries().size());
    }

    /**
     * A document submitted again is not registered twice: the second submission refers to the entry the
     * first one registered. The hash compares regardless of case, and the entry UUID it was registered with
     * may come along. This does not apply to another patient.
     */
    @Test
    void anIdenticalDocumentSubmittedAgainReusesTheRegisteredEntry() {
        var first = SampleData.createRegisterDocumentSet();
        var registered = first.getDocumentEntries().get(0);
        registered.setHash("ABCDEF0123456789ABCDEF0123456789ABCDEF01");
        registry.register(first);

        var second = fresh(SampleData.createRegisterDocumentSet());
        var again = second.getDocumentEntries().get(0);
        again.setUniqueId(registered.getUniqueId());
        again.setHash(registered.getHash().toLowerCase());
        // the client refers to the document by the entry UUID it was registered with
        again.setEntryUuid(registered.getEntryUuid());
        second.getAssociations().stream()
                .filter(association -> association.getTargetUuid().equals("document01"))
                .forEach(association -> association.setTargetUuid(registered.getEntryUuid()));
        registry.register(second);

        assertEquals(List.of(registered), documentEntries());
        assertTrue(second.getAssociations().stream()
                .anyMatch(association -> association.getTargetUuid().equals(registered.getEntryUuid())));

        var third = fresh(SampleData.createRegisterDocumentSet());
        third.getSubmissionSet().getPatientId().setId("another patient");
        third.getDocumentEntries().get(0).setUniqueId(registered.getUniqueId());
        assertDuplicate(third);
    }

    /**
     * Replacing a document deprecates it, and the replacement joins the folders of the replaced document,
     * whose update time is set. The store does all of this when the submission is registered.
     */
    @Test
    void aReplacementDeprecatesTheOriginalAndJoinsItsFolders() {
        var first = SampleData.createRegisterDocumentSet();
        var original = first.getDocumentEntries().get(0);
        var folder = first.getFolders().get(0);
        registry.register(first);
        var longAgo = new MetadataUpdate();
        longAgo.touch(folder.getEntryUuid(), new Timestamp(ZonedDateTime.parse("2000-01-01T00:00:00Z"), Timestamp.Precision.SECOND));
        store.register(longAgo);

        var second = fresh(SampleData.createRegisterDocumentSet());
        second.getFolders().clear();
        second.getAssociations().removeIf(association -> !association.getSourceUuid().equals("submissionSet01")
                || association.getTargetUuid().equals("folder01") || association.getTargetUuid().equals("docFolderAss"));
        second.getAssociations().add(Associations.relationship(DocumentRelationship.REPLACE,
                second.getDocumentEntries().get(0), original.getEntryUuid()));
        registry.register(second);

        var replacement = second.getDocumentEntries().get(0);
        assertEquals(AvailabilityStatus.DEPRECATED, stored(DocumentEntry.class, original.getEntryUuid()).getAvailabilityStatus());
        assertEquals(AvailabilityStatus.APPROVED, stored(DocumentEntry.class, replacement.getEntryUuid()).getAvailabilityStatus());
        assertTrue(stored(Folder.class, folder.getEntryUuid()).getLastUpdateTime().getDateTime().getYear() > 2000);
        assertTrue(store.getEntries().stream()
                .filter(Association.class::isInstance)
                .map(Association.class::cast)
                .anyMatch(association -> association.getSourceUuid().equals(folder.getEntryUuid())
                        && association.getTargetUuid().equals(replacement.getEntryUuid())));
    }

    /**
     * A submission that replaces a document and appends to it at once: the addendum is deprecated with the
     * document it was added to, although both arrive together.
     */
    @Test
    void aReplacementAlsoDeprecatesAnAddendumOfTheSameSubmission() {
        var first = SampleData.createRegisterDocumentSet();
        var original = first.getDocumentEntries().get(0);
        registry.register(first);

        var second = fresh(SampleData.createRegisterDocumentSet());
        var addendum = SampleData.createDocumentEntry(second.getSubmissionSet().getPatientId());
        addendum.setEntryUuid("document02");
        addendum.setUniqueId("1.2.3." + OIDS.incrementAndGet());
        second.getDocumentEntries().add(addendum);
        second.getAssociations().add(Associations.member(second.getSubmissionSet(), addendum, AssociationLabel.ORIGINAL));
        second.getAssociations().add(Associations.relationship(DocumentRelationship.REPLACE,
                second.getDocumentEntries().get(0), original.getEntryUuid()));
        second.getAssociations().add(Associations.relationship(DocumentRelationship.APPEND,
                addendum, original.getEntryUuid()));
        registry.register(second);

        assertEquals(AvailabilityStatus.DEPRECATED, stored(DocumentEntry.class, original.getEntryUuid()).getAvailabilityStatus());
        assertEquals(AvailabilityStatus.DEPRECATED, stored(DocumentEntry.class, addendum.getEntryUuid()).getAvailabilityStatus());
        assertEquals(AvailabilityStatus.APPROVED,
                stored(DocumentEntry.class, second.getDocumentEntries().get(0).getEntryUuid()).getAvailabilityStatus());
    }

    /** A replaced document that the same submission puts into a new folder: the replacement joins it. */
    @Test
    void aReplacementJoinsAFolderOfTheSameSubmission() {
        var first = SampleData.createRegisterDocumentSet();
        var original = first.getDocumentEntries().get(0);
        registry.register(first);

        var second = fresh(SampleData.createRegisterDocumentSet());
        // the new folder gets the registered document as member, and the new document replaces it
        second.getAssociations().removeIf(association -> association.getEntryUuid().startsWith("docFolder"));
        second.getAssociations().addAll(
                Associations.folderMembership(second.getSubmissionSet(), second.getFolders().get(0), original).toList());
        second.getAssociations().add(Associations.relationship(DocumentRelationship.REPLACE,
                second.getDocumentEntries().get(0), original.getEntryUuid()));
        registry.register(second);

        var folder = second.getFolders().get(0);
        var replacement = second.getDocumentEntries().get(0);
        assertEquals(1, store.getEntries().stream()
                .filter(Association.class::isInstance)
                .map(Association.class::cast)
                .filter(association -> association.getSourceUuid().equals(folder.getEntryUuid())
                        && association.getTargetUuid().equals(replacement.getEntryUuid()))
                .count());
    }

    /** A client that did not receive the response may send the submission again; nothing changes. */
    @Test
    void anIdenticalSubmissionSentAgainIsAccepted() {
        registry.register(withHashAndSize(SampleData.createRegisterDocumentSet()));
        var registered = store.getEntries();

        assertEquals(Status.SUCCESS, registry.register(withHashAndSize(SampleData.createRegisterDocumentSet())).getStatus());

        assertEquals(registered, store.getEntries());
    }

    /** Only an identical repeat is accepted; one with anything new is a duplicate submission set. */
    @Test
    void aPartlyNewSubmissionWithARegisteredSubmissionSetIsRejected() {
        registry.register(withHashAndSize(SampleData.createRegisterDocumentSet()));

        var again = withHashAndSize(SampleData.createRegisterDocumentSet());
        again.getDocumentEntries().get(0).setUniqueId("1.2.3.new");
        assertDuplicate(again);
    }

    /**
     * A submission that repeats every entry of a registered one, but adds associations between them, is no
     * repeat. Its submission set is a duplicate then.
     */
    @Test
    void aSubmissionWithARegisteredSubmissionSetAndNewAssociationsIsRejected() {
        var first = withHashAndSize(SampleData.createRegisterDocumentSet());
        first.getAssociations().removeIf(association -> association.getEntryUuid().startsWith("docFolder"));
        registry.register(first);

        assertDuplicate(withHashAndSize(SampleData.createRegisterDocumentSet()));
    }

    /** A deprecated document must not be appended to or transformed any further. */
    @Test
    void aDeprecatedDocumentCannotBeAppendedTo() {
        var first = SampleData.createRegisterDocumentSet();
        var original = first.getDocumentEntries().get(0);
        registry.register(first);
        var deprecation = new MetadataUpdate();
        deprecation.changeStatus(original.getEntryUuid(), AvailabilityStatus.DEPRECATED);
        store.register(deprecation);

        var second = fresh(SampleData.createRegisterDocumentSet());
        second.getAssociations().add(Associations.relationship(DocumentRelationship.APPEND,
                second.getDocumentEntries().get(0), original.getEntryUuid()));
        assertError(ErrorCode.REGISTRY_DEPRECATED_DOCUMENT_ERROR, second);
    }

    /** A replaced document is deprecated, and its replacement is the only one it can have. */
    @Test
    void aDeprecatedDocumentCannotBeReplacedAgain() {
        var first = SampleData.createRegisterDocumentSet();
        var original = first.getDocumentEntries().get(0);
        registry.register(first);
        var deprecation = new MetadataUpdate();
        deprecation.changeStatus(original.getEntryUuid(), AvailabilityStatus.DEPRECATED);
        store.register(deprecation);

        var second = fresh(SampleData.createRegisterDocumentSet());
        second.getAssociations().add(Associations.relationship(DocumentRelationship.REPLACE,
                second.getDocumentEntries().get(0), original.getEntryUuid()));
        assertError(ErrorCode.REGISTRY_DEPRECATED_DOCUMENT_ERROR, second);
    }

    /** An association must not refer to an entry that is neither in the submission nor registered. */
    @Test
    void anAssociationToAnUnknownEntryIsRejected() {
        var register = SampleData.createRegisterDocumentSet();
        register.getAssociations().add(Associations.relationship(DocumentRelationship.REPLACE,
                register.getDocumentEntries().get(0), URN.UUID_PREFIX + UUID.randomUUID()));

        assertError(ErrorCode.UNRESOLVED_REFERENCE_EXCEPTION, register);
        assertTrue(store.getEntries().isEmpty());
    }

    private void assertRejected(ValidationMessage expected, RegisterDocumentSet register) {
        var exception = assertThrows(XDSMetaDataException.class, () -> registry.register(register));
        assertEquals(expected, exception.getValidationMessage());
    }

    private void assertDuplicate(RegisterDocumentSet register) {
        assertError(ErrorCode.DUPLICATE_UNIQUE_ID_IN_REGISTRY, register);
    }

    private void assertError(ErrorCode expected, RegisterDocumentSet register) {
        var exception = assertThrows(XdsRuntimeException.class, () -> registry.register(register));
        assertEquals(expected, exception.getErrorCode());
    }

    private static RegisterDocumentSet withHashAndSize(RegisterDocumentSet register) {
        register.getDocumentEntries().get(0).setHash("ABCDEF0123456789ABCDEF0123456789ABCDEF01");
        register.getDocumentEntries().get(0).setSize(100L);
        return register;
    }

    /** Gives the sample submission unique IDs of its own; its entry UUIDs are symbolic and get replaced. */
    private static RegisterDocumentSet fresh(RegisterDocumentSet register) {
        List.<XDSMetaClass>of(register.getSubmissionSet(), register.getDocumentEntries().get(0), register.getFolders().get(0))
                .forEach(entry -> entry.setUniqueId("1.2.3." + OIDS.incrementAndGet()));
        return register;
    }

    /** @return the registered entry with the given UUID, as the store holds it */
    private <T> T stored(Class<T> type, String entryUuid) {
        return store.getEntries().stream()
                .filter(entry -> entryUuid.equals(entry.getEntryUuid()))
                .map(type::cast)
                .findFirst()
                .orElseThrow();
    }

    private List<DocumentEntry> documentEntries() {
        return store.getEntries().stream().filter(DocumentEntry.class::isInstance).map(DocumentEntry.class::cast).toList();
    }
}
