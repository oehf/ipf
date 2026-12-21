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
package org.openehealth.ipf.commons.ihe.xds.core.metadata;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.openehealth.ipf.commons.core.URN;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link Associations}.
 */
public class AssociationsTest {

    private static final String EXISTING_UUID = "urn:uuid:8ace0e1c-7dd9-47a0-9e7d-d673beb052e0";
    private static final String OTHER_UUID = "urn:uuid:aa0da13b-51b0-4c2e-868c-cef8d7e1bc3d";

    private SubmissionSet submissionSet;
    private DocumentEntry documentEntry;
    private Folder folder;

    @BeforeEach
    public void setUp() {
        var patientId = new Identifiable("id3", new AssigningAuthority("1.3"));
        submissionSet = SampleData.createSubmissionSet(patientId);
        documentEntry = SampleData.createDocumentEntry(patientId);
        folder = SampleData.createFolder(patientId);
    }

    @Test
    public void submissionSetMemberOfDocumentEntry() {
        var association = Associations.member(submissionSet, documentEntry, AssociationLabel.ORIGINAL);
        assertEquals(AssociationType.HAS_MEMBER, association.getAssociationType());
        assertEquals("submissionSet01", association.getSourceUuid());
        assertEquals("document01", association.getTargetUuid());
        assertEquals(AssociationLabel.ORIGINAL, association.getLabel());
        assertTrue(association.getEntryUuid().startsWith(URN.UUID_PREFIX));
    }

    @Test
    public void submissionSetMemberOfFolder() {
        var association = Associations.member(submissionSet, folder);
        assertEquals(AssociationType.HAS_MEMBER, association.getAssociationType());
        assertEquals("submissionSet01", association.getSourceUuid());
        assertEquals("folder01", association.getTargetUuid());
        assertNull(association.getLabel());
    }

    @Test
    public void folderMembershipComesWithSubmissionSetAssociation() {
        var membership = Associations.folderMembership(submissionSet, folder, documentEntry);
        assertEquals("folder01", membership.folderToDocumentEntry().getSourceUuid());
        assertEquals("document01", membership.folderToDocumentEntry().getTargetUuid());
        assertNull(membership.folderToDocumentEntry().getLabel());
        assertEquals("submissionSet01", membership.submissionSetToAssociation().getSourceUuid());
        assertEquals(membership.folderToDocumentEntry().getEntryUuid(),
                membership.submissionSetToAssociation().getTargetUuid());
        assertEquals(2, membership.toList().size());
    }

    @Test
    public void relationshipToExistingDocumentEntry() {
        var code = new Code("code", new LocalizedString("display"), "scheme");
        var association = Associations.relationship(DocumentRelationship.REPLACE, documentEntry, EXISTING_UUID, code);
        assertEquals(AssociationType.REPLACE, association.getAssociationType());
        assertEquals("document01", association.getSourceUuid());
        assertEquals(EXISTING_UUID, association.getTargetUuid());
        assertEquals(code, association.getDocCode());
    }

    @Test
    public void relationshipBetweenDocumentEntriesWithDocumentationCode() {
        var code = new Code("code", new LocalizedString("display"), "scheme");
        var target = existingDocumentEntry();
        var association = Associations.relationship(DocumentRelationship.TRANSFORM, documentEntry, target, code);
        assertEquals(AssociationType.TRANSFORM, association.getAssociationType());
        assertEquals("document01", association.getSourceUuid());
        assertEquals(EXISTING_UUID, association.getTargetUuid());
        assertEquals(code, association.getDocCode());
    }

    @Test
    public void relationshipRejectsSymbolicTargetId() {
        assertThrows(IllegalArgumentException.class,
                () -> Associations.relationship(DocumentRelationship.APPEND, documentEntry, "document02"));
    }

    @Test
    public void documentRelationshipMapsAssociationTypes() {
        assertEquals(DocumentRelationship.SIGNS, DocumentRelationship.of(AssociationType.SIGNS).orElseThrow());
        assertTrue(DocumentRelationship.of(AssociationType.HAS_MEMBER).isEmpty());
        assertTrue(DocumentRelationship.of(AssociationType.IS_SNAPSHOT_OF).isEmpty());
    }

    @Test
    public void factoriesRejectObjectsWithoutEntryUuid() {
        documentEntry.setEntryUuid(null);
        assertThrows(IllegalArgumentException.class,
                () -> Associations.member(submissionSet, documentEntry, AssociationLabel.ORIGINAL));
    }

    @Test
    public void snapshotRequiresStableSource() {
        documentEntry.setType(DocumentEntryType.ON_DEMAND);
        assertThrows(IllegalArgumentException.class, () -> Associations.snapshot(documentEntry, EXISTING_UUID));
        documentEntry.setType(DocumentEntryType.STABLE);
        assertEquals(AssociationType.IS_SNAPSHOT_OF,
                Associations.snapshot(documentEntry, EXISTING_UUID).getAssociationType());
    }

    @Test
    public void newVersionTakesPreviousVersionFromExistingEntry() {
        var existing = existingDocumentEntry();
        documentEntry.setLogicalUuid(EXISTING_UUID);
        documentEntry.setEntryUuid(OTHER_UUID);
        documentEntry.setUniqueId(existing.getUniqueId());

        var association = Associations.newVersion(submissionSet, existing, documentEntry, false);
        assertEquals(AssociationType.HAS_MEMBER, association.getAssociationType());
        assertEquals(OTHER_UUID, association.getTargetUuid());
        assertEquals(AssociationLabel.ORIGINAL, association.getLabel());
        assertEquals("3", association.getPreviousVersion());
        assertEquals(Boolean.FALSE, association.getAssociationPropagation());
    }

    @Test
    public void newVersionRejectsMismatchingIdentity() {
        var existing = existingDocumentEntry();
        documentEntry.setEntryUuid(OTHER_UUID);
        documentEntry.setUniqueId(existing.getUniqueId());

        documentEntry.setLogicalUuid(null);
        assertThrows(IllegalArgumentException.class,
                () -> Associations.newVersion(submissionSet, existing, documentEntry, true));

        documentEntry.setLogicalUuid(EXISTING_UUID);
        documentEntry.setEntryUuid(EXISTING_UUID);
        assertThrows(IllegalArgumentException.class,
                () -> Associations.newVersion(submissionSet, existing, documentEntry, true));

        documentEntry.setEntryUuid(OTHER_UUID);
        documentEntry.setUniqueId("1.2.3.4.5");
        assertThrows(IllegalArgumentException.class,
                () -> Associations.newVersion(submissionSet, existing, documentEntry, true));
    }

    @Test
    public void newVersionRequiresVersionOfExistingEntry() {
        var existing = existingDocumentEntry();
        existing.setVersion(null);
        documentEntry.setLogicalUuid(EXISTING_UUID);
        documentEntry.setEntryUuid(OTHER_UUID);
        documentEntry.setUniqueId(existing.getUniqueId());
        assertThrows(IllegalArgumentException.class,
                () -> Associations.newVersion(submissionSet, existing, documentEntry, true));
    }

    @Test
    public void updateAvailabilityStatusSetsBothStatusSlots() {
        var association = Associations.updateAvailabilityStatus(submissionSet, EXISTING_UUID,
                AvailabilityStatus.APPROVED, AvailabilityStatus.DEPRECATED);
        assertEquals(AssociationType.UPDATE_AVAILABILITY_STATUS, association.getAssociationType());
        assertEquals("submissionSet01", association.getSourceUuid());
        assertEquals(AvailabilityStatus.APPROVED, association.getOriginalStatus());
        assertEquals(AvailabilityStatus.DEPRECATED, association.getNewStatus());
        assertThrows(IllegalArgumentException.class, () -> Associations.updateAvailabilityStatus(submissionSet,
                EXISTING_UUID, AvailabilityStatus.APPROVED, AvailabilityStatus.APPROVED));
    }

    @Test
    public void submitAssociationWrapsAssociationBetweenExistingObjects() {
        var append = new Association(AssociationType.APPEND, null, EXISTING_UUID, OTHER_UUID);
        var submitted = Associations.submit(submissionSet, append);
        assertSame(append, submitted.association());
        assertNotNull(append.getEntryUuid());
        assertEquals(AssociationType.SUBMIT_ASSOCIATION, submitted.trigger().getAssociationType());
        assertEquals("submissionSet01", submitted.trigger().getSourceUuid());
        assertEquals(append.getEntryUuid(), submitted.trigger().getTargetUuid());

        var withSymbolicSource = new Association(AssociationType.APPEND, null, "document01", OTHER_UUID);
        assertThrows(IllegalArgumentException.class, () -> Associations.submit(submissionSet, withSymbolicSource));
    }

    @Test
    public void updateAvailabilityStatusOfExistingDocumentEntryUsesItsCurrentStatus() {
        var existing = existingDocumentEntry();
        existing.setAvailabilityStatus(AvailabilityStatus.DEPRECATED);
        var association = Associations.updateAvailabilityStatus(submissionSet, existing, AvailabilityStatus.APPROVED);
        assertEquals(EXISTING_UUID, association.getTargetUuid());
        assertEquals(AvailabilityStatus.DEPRECATED, association.getOriginalStatus());
        assertEquals(AvailabilityStatus.APPROVED, association.getNewStatus());

        existing.setAvailabilityStatus(null);
        assertThrows(IllegalArgumentException.class,
                () -> Associations.updateAvailabilityStatus(submissionSet, existing, AvailabilityStatus.APPROVED));
    }

    @Test
    public void updateAvailabilityStatusOfExistingFolderRequiresUuidFormat() {
        folder.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        assertThrows(IllegalArgumentException.class,
                () -> Associations.updateAvailabilityStatus(submissionSet, folder, AvailabilityStatus.DEPRECATED));
        folder.setEntryUuid(EXISTING_UUID);
        var association = Associations.updateAvailabilityStatus(submissionSet, folder, AvailabilityStatus.DEPRECATED);
        assertEquals(AvailabilityStatus.APPROVED, association.getOriginalStatus());
    }

    @Test
    public void updateAvailabilityStatusOfRelationshipAssumesApproved() {
        var append = new Association(AssociationType.APPEND, EXISTING_UUID, OTHER_UUID, EXISTING_UUID);
        var association = Associations.updateAvailabilityStatus(submissionSet, append, AvailabilityStatus.DEPRECATED);
        assertEquals(EXISTING_UUID, association.getTargetUuid());
        assertEquals(AvailabilityStatus.APPROVED, association.getOriginalStatus());

        var snapshot = new Association(AssociationType.IS_SNAPSHOT_OF, EXISTING_UUID, OTHER_UUID, EXISTING_UUID);
        snapshot.setAvailabilityStatus(AvailabilityStatus.DEPRECATED);
        assertEquals(AvailabilityStatus.DEPRECATED, Associations.updateAvailabilityStatus(
                submissionSet, snapshot, AvailabilityStatus.APPROVED).getOriginalStatus());
    }

    @Test
    public void updateAvailabilityStatusOfAssociationRejectsSubmissionSetAndTriggerAssociations() {
        var folderMembership = new Association(AssociationType.HAS_MEMBER, EXISTING_UUID, OTHER_UUID, EXISTING_UUID);
        assertEquals(AssociationType.UPDATE_AVAILABILITY_STATUS, Associations.updateAvailabilityStatus(
                submissionSet, folderMembership, AvailabilityStatus.DEPRECATED).getAssociationType());

        var submissionSetMember = new Association(AssociationType.HAS_MEMBER, EXISTING_UUID, OTHER_UUID, EXISTING_UUID);
        submissionSetMember.setLabel(AssociationLabel.ORIGINAL);
        assertThrows(IllegalArgumentException.class, () -> Associations.updateAvailabilityStatus(
                submissionSet, submissionSetMember, AvailabilityStatus.DEPRECATED));

        var trigger = new Association(AssociationType.SUBMIT_ASSOCIATION, EXISTING_UUID, OTHER_UUID, EXISTING_UUID);
        assertThrows(IllegalArgumentException.class, () -> Associations.updateAvailabilityStatus(
                submissionSet, trigger, AvailabilityStatus.DEPRECATED));
    }

    @Test
    public void updateAvailabilityStatusRequiresEntryUuidOfExistingObject() {
        var existing = existingDocumentEntry();
        existing.setEntryUuid(null);
        assertMissingEntryUuid(() -> Associations.updateAvailabilityStatus(
                submissionSet, existing, AvailabilityStatus.DEPRECATED));

        folder.setEntryUuid(null);
        folder.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        assertMissingEntryUuid(() -> Associations.updateAvailabilityStatus(
                submissionSet, folder, AvailabilityStatus.DEPRECATED));

        var append = new Association(AssociationType.APPEND, null, OTHER_UUID, EXISTING_UUID);
        assertMissingEntryUuid(() -> Associations.updateAvailabilityStatus(
                submissionSet, append, AvailabilityStatus.DEPRECATED));
    }

    @Test
    public void updateAvailabilityStatusRejectsSubmissionSets() {
        var existing = SampleData.createSubmissionSet(new Identifiable("id3", new AssigningAuthority("1.3")));
        existing.setEntryUuid(EXISTING_UUID);
        existing.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        assertThrows(IllegalArgumentException.class, () -> Associations.updateAvailabilityStatus(
                submissionSet, existing, AvailabilityStatus.DEPRECATED));
    }

    private static void assertMissingEntryUuid(Executable executable) {
        var exception = assertThrows(IllegalArgumentException.class, executable);
        assertTrue(exception.getMessage().endsWith("has no entryUUID"), exception.getMessage());
    }

    private static DocumentEntry existingDocumentEntry() {
        var existing = SampleData.createDocumentEntry(new Identifiable("id3", new AssigningAuthority("1.3")));
        existing.setEntryUuid(EXISTING_UUID);
        existing.setLogicalUuid(EXISTING_UUID);
        existing.setVersion(new Version("3"));
        return existing;
    }
}
