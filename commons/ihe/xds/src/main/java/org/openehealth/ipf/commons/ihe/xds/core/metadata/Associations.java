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

import lombok.NonNull;
import org.openehealth.ipf.commons.core.URN;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Factory methods for {@link Association}s that follow the XDS metadata model.
 * <p>
 * Each method creates one kind of association as defined in ITI TF-3: 4.2.2 or in the Update
 * Document Set [ITI-57] transaction. The parameter types determine which kinds of objects may be
 * connected, and each method only sets the slots that are allowed for its kind of association.
 * Associations that the specification requires to be submitted together are returned together.
 * <p>
 * Objects passed into these methods must already have an entryUUID, because the association refers
 * to them by this value. Objects that only exist in the receiving actor are referenced by their
 * entryUUID, which must be in <code>urn:uuid:</code> format. Use the request builders (for example
 * {@link org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet#supportiveBuilderWith(SubmissionSet)})
 * if the entryUUIDs are to be assigned automatically.
 * <p>
 * Each created association gets a new random entryUUID.
 *
 * @author Christian Ohr
 * @since 6.2
 */
public final class Associations {

    private Associations() {
    }

    /**
     * A Folder to DocumentEntry HasMember association together with the SubmissionSet HasMember
     * association that ITI TF-3: 4.2.2.1.3 requires for it.
     *
     * @param folderToDocumentEntry the association from the Folder to the DocumentEntry.
     * @param submissionSetToAssociation the association from the SubmissionSet to
     *          <code>folderToDocumentEntry</code>.
     */
    public record FolderMembership(Association folderToDocumentEntry, Association submissionSetToAssociation) {
        /**
         * @return both associations in the order in which they reference each other.
         */
        public List<Association> toList() {
            return List.of(folderToDocumentEntry, submissionSetToAssociation);
        }
    }

    /**
     * An association that is submitted for objects already present in the receiving actor,
     * together with the SubmitAssociation trigger association of the Update Document Set [ITI-57]
     * transaction.
     *
     * @param trigger the SubmitAssociation association from the SubmissionSet.
     * @param association the association that is submitted.
     */
    public record SubmittedAssociation(Association trigger, Association association) {
        /**
         * @return both associations in the order in which they reference each other.
         */
        public List<Association> toList() {
            return List.of(trigger, association);
        }
    }

    /**
     * Creates the HasMember association between a SubmissionSet and a DocumentEntry
     * (ITI TF-3: 4.2.2.1.1).
     *
     * @param submissionSet the SubmissionSet.
     * @param documentEntry the DocumentEntry.
     * @param label {@link AssociationLabel#ORIGINAL} if the DocumentEntry is submitted with this
     *          SubmissionSet, or {@link AssociationLabel#REFERENCE} if it is only referenced.
     * @return the association.
     */
    public static Association member(@NonNull SubmissionSet submissionSet, @NonNull DocumentEntry documentEntry,
                                     @NonNull AssociationLabel label) {
        var association = create(AssociationType.HAS_MEMBER,
                entryUuidOf(submissionSet, "SubmissionSet"),
                entryUuidOf(documentEntry, "DocumentEntry"));
        association.setLabel(label);
        return association;
    }

    /**
     * Creates the HasMember association between a SubmissionSet and a Folder (ITI TF-3: 4.2.2.1.2).
     *
     * @param submissionSet the SubmissionSet.
     * @param folder the Folder.
     * @return the association.
     */
    public static Association member(@NonNull SubmissionSet submissionSet, @NonNull Folder folder) {
        return create(AssociationType.HAS_MEMBER,
                entryUuidOf(submissionSet, "SubmissionSet"),
                entryUuidOf(folder, "Folder"));
    }

    /**
     * Creates the associations that make a DocumentEntry a member of a Folder
     * (ITI TF-3: 4.2.2.1.3 and 4.2.2.1.4).
     * <p>
     * The Folder and the DocumentEntry may be new in this submission or already present in the
     * receiving actor.
     *
     * @param submissionSet the SubmissionSet of the submission.
     * @param folder the Folder.
     * @param documentEntry the DocumentEntry that becomes a member of the Folder.
     * @return the Folder to DocumentEntry association and the SubmissionSet association that
     *          refers to it.
     */
    public static FolderMembership folderMembership(@NonNull SubmissionSet submissionSet, @NonNull Folder folder,
                                                    @NonNull DocumentEntry documentEntry) {
        var folderToDocumentEntry = create(AssociationType.HAS_MEMBER,
                entryUuidOf(folder, "Folder"),
                entryUuidOf(documentEntry, "DocumentEntry"));
        var submissionSetToAssociation = create(AssociationType.HAS_MEMBER,
                entryUuidOf(submissionSet, "SubmissionSet"),
                folderToDocumentEntry.getEntryUuid());
        return new FolderMembership(folderToDocumentEntry, submissionSetToAssociation);
    }

    /**
     * Creates a document relationship from a new DocumentEntry to a DocumentEntry that is already
     * present in the receiving actor (ITI TF-3: 4.2.2.2).
     *
     * @param relationship the kind of relationship.
     * @param source the new DocumentEntry that is submitted.
     * @param targetUuid the entryUUID of the existing DocumentEntry in <code>urn:uuid:</code> format.
     * @return the association.
     */
    public static Association relationship(@NonNull DocumentRelationship relationship,
                                           @NonNull DocumentEntry source,
                                           @NonNull String targetUuid) {
        return create(relationship.getAssociationType(),
                entryUuidOf(source, "source DocumentEntry"),
                requireUuidFormat(targetUuid, "target DocumentEntry"));
    }

    /**
     * Creates a document relationship from a new DocumentEntry to a DocumentEntry that is already
     * present in the receiving actor and documents it with a code (ITI TF-3: 4.2.2.2).
     *
     * @param relationship the kind of relationship.
     * @param source the new DocumentEntry that is submitted.
     * @param targetUuid the entryUUID of the existing DocumentEntry in <code>urn:uuid:</code> format.
     * @param documentationCode the code that documents the relationship (associationDocumentation).
     * @return the association.
     */
    public static Association relationship(@NonNull DocumentRelationship relationship,
                                           @NonNull DocumentEntry source,
                                           @NonNull String targetUuid,
                                           @NonNull Code documentationCode) {
        var association = relationship(relationship, source, targetUuid);
        association.setDocCode(documentationCode);
        return association;
    }

    /**
     * Creates a document relationship between two DocumentEntries that are both submitted in the
     * same submission, or whose target was retrieved from the receiving actor (ITI TF-3: 4.2.2.2).
     *
     * @param relationship the kind of relationship.
     * @param source the new DocumentEntry that is submitted.
     * @param target the related DocumentEntry.
     * @return the association.
     */
    public static Association relationship(@NonNull DocumentRelationship relationship, @NonNull DocumentEntry source,
                                           @NonNull DocumentEntry target) {
        return create(relationship.getAssociationType(),
                entryUuidOf(source, "source DocumentEntry"),
                entryUuidOf(target, "target DocumentEntry"));
    }

    /**
     * Creates the IsSnapshotOf association from a Stable DocumentEntry to the On-Demand
     * DocumentEntry it is a snapshot of (ITI TF-3: 4.2.2.2.6).
     *
     * @param snapshot the Stable DocumentEntry that represents the snapshot.
     * @param onDemandUuid the entryUUID of the existing On-Demand DocumentEntry in
     *          <code>urn:uuid:</code> format.
     * @return the association.
     */
    public static Association snapshot(@NonNull DocumentEntry snapshot, @NonNull String onDemandUuid) {
        if (snapshot.getType() != DocumentEntryType.STABLE) {
            throw new IllegalArgumentException("The snapshot DocumentEntry must be a Stable DocumentEntry");
        }
        return create(AssociationType.IS_SNAPSHOT_OF,
                entryUuidOf(snapshot, "snapshot DocumentEntry"),
                requireUuidFormat(onDemandUuid, "On-Demand DocumentEntry"));
    }

    /**
     * Creates the SubmissionSet HasMember association for a new version of a DocumentEntry in an
     * Update Document Set [ITI-57] transaction.
     * <p>
     * The PreviousVersion slot is taken from the version of the existing DocumentEntry.
     *
     * @param submissionSet the SubmissionSet.
     * @param existing the current version of the DocumentEntry, as retrieved from the receiving actor.
     * @param update the new version of the DocumentEntry.
     * @param associationPropagation <code>true</code> if the receiving actor should copy the
     *          associations of the existing version to the new version.
     * @return the association.
     */
    public static Association newVersion(@NonNull SubmissionSet submissionSet, @NonNull DocumentEntry existing,
                                         @NonNull DocumentEntry update, boolean associationPropagation) {
        if (existing.getType() != update.getType()) {
            throw new IllegalArgumentException("Both versions of the DocumentEntry must have the same type");
        }
        var association = newVersionAssociation(submissionSet, existing, update, associationPropagation, "DocumentEntry");
        association.setLabel(AssociationLabel.ORIGINAL);
        return association;
    }

    /**
     * Creates the SubmissionSet HasMember association for a new version of a Folder in an
     * Update Document Set [ITI-57] transaction.
     * <p>
     * The PreviousVersion slot is taken from the version of the existing Folder.
     *
     * @param submissionSet the SubmissionSet.
     * @param existing the current version of the Folder, as retrieved from the receiving actor.
     * @param update the new version of the Folder.
     * @param associationPropagation <code>true</code> if the receiving actor should copy the
     *          associations of the existing version to the new version.
     * @return the association.
     */
    public static Association newVersion(@NonNull SubmissionSet submissionSet, @NonNull Folder existing,
                                         @NonNull Folder update, boolean associationPropagation) {
        return newVersionAssociation(submissionSet, existing, update, associationPropagation, "Folder");
    }

    /**
     * Creates the UpdateAvailabilityStatus association of an Update Document Set [ITI-57]
     * transaction, which changes the availabilityStatus of a DocumentEntry, Folder, or Association
     * that is already present in the receiving actor.
     *
     * @param submissionSet the SubmissionSet.
     * @param targetUuid the entryUUID of the object to change in <code>urn:uuid:</code> format.
     * @param originalStatus the current availabilityStatus of the object.
     * @param newStatus the availabilityStatus that the object shall have afterward.
     * @return the association.
     */
    public static Association updateAvailabilityStatus(@NonNull SubmissionSet submissionSet,
                                                       @NonNull String targetUuid,
                                                       @NonNull AvailabilityStatus originalStatus,
                                                       @NonNull AvailabilityStatus newStatus) {
        if (originalStatus == newStatus) {
            throw new IllegalArgumentException("The new availabilityStatus must differ from the original one");
        }
        var association = create(AssociationType.UPDATE_AVAILABILITY_STATUS,
                entryUuidOf(submissionSet, "SubmissionSet"),
                requireUuidFormat(targetUuid, "target object"));
        association.setOriginalStatus(originalStatus);
        association.setNewStatus(newStatus);
        return association;
    }

    /**
     * Creates the UpdateAvailabilityStatus association of an Update Document Set [ITI-57]
     * transaction, which changes the availabilityStatus of an existing DocumentEntry.
     * <p>
     * The OriginalStatus slot is taken from the availabilityStatus of the existing DocumentEntry.
     * ITI-57 also requires the DocumentEntry to be the most recent version, which only the
     * receiving actor can check.
     *
     * @param submissionSet the SubmissionSet.
     * @param existing the DocumentEntry, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the DocumentEntry shall have afterward.
     * @return the association.
     */
    public static Association updateAvailabilityStatus(@NonNull SubmissionSet submissionSet,
                                                       @NonNull DocumentEntry existing,
                                                       @NonNull AvailabilityStatus newStatus) {
        return updateAvailabilityStatus(submissionSet, existing.getEntryUuid(),
                currentStatusOf(existing, "DocumentEntry"), newStatus);
    }

    /**
     * Creates the UpdateAvailabilityStatus association of an Update Document Set [ITI-57]
     * transaction, which changes the availabilityStatus of an existing Folder.
     * <p>
     * The OriginalStatus slot is taken from the availabilityStatus of the existing Folder.
     * ITI-57 also requires the Folder to be the most recent version, which only the receiving
     * actor can check.
     *
     * @param submissionSet the SubmissionSet.
     * @param existing the Folder, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the Folder shall have afterward.
     * @return the association.
     */
    public static Association updateAvailabilityStatus(@NonNull SubmissionSet submissionSet,
                                                       @NonNull Folder existing,
                                                       @NonNull AvailabilityStatus newStatus) {
        return updateAvailabilityStatus(submissionSet, existing.getEntryUuid(),
                currentStatusOf(existing, "Folder"), newStatus);
    }

    /**
     * Creates the UpdateAvailabilityStatus association of an Update Document Set [ITI-57]
     * transaction, which deprecates or undeprecates an existing association.
     * <p>
     * ITI-57 only allows this for document relationships (ITI TF-3: 4.2.2.2) and for HasMember
     * associations from a Folder. This method rejects all other association types, and it rejects
     * HasMember associations that carry a SubmissionSetStatus or PreviousVersion slot, because
     * these come from a SubmissionSet. Whether the source of any other HasMember association is a
     * Folder can only be checked by the receiving actor.
     * <p>
     * The OriginalStatus slot is taken from the availabilityStatus of the existing association.
     * If the association has no availabilityStatus, Approved is assumed, as ITI-57 specifies.
     *
     * @param submissionSet the SubmissionSet.
     * @param existing the association, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the association shall have afterward.
     * @return the association.
     */
    public static Association updateAvailabilityStatus(@NonNull SubmissionSet submissionSet,
                                                       @NonNull Association existing,
                                                       @NonNull AvailabilityStatus newStatus) {
        var type = existing.getAssociationType();
        var isRelationship = DocumentRelationship.of(type).isPresent() || type == AssociationType.IS_SNAPSHOT_OF;
        var isFolderMembership = type == AssociationType.HAS_MEMBER
                && existing.getLabel() == null
                && existing.getPreviousVersion() == null;
        if (!isRelationship && !isFolderMembership) {
            throw new IllegalArgumentException("The availabilityStatus can only be changed for document relationships "
                    + "and Folder HasMember associations, but the association has type " + type);
        }
        var originalStatus = Objects.requireNonNullElse(existing.getAvailabilityStatus(), AvailabilityStatus.APPROVED);
        return updateAvailabilityStatus(submissionSet, existing.getEntryUuid(), originalStatus, newStatus);
    }

    /**
     * Wraps an association between objects that are already present in the receiving actor into
     * a SubmitAssociation association of an Update Document Set [ITI-57] transaction.
     *
     * @param submissionSet the SubmissionSet.
     * @param association the association to submit. Its source and target must be in
     *          <code>urn:uuid:</code> format and must not reference the SubmissionSet.
     * @return the trigger association and the submitted association.
     */
    public static SubmittedAssociation submit(@NonNull SubmissionSet submissionSet,
                                              @NonNull Association association) {
        var submissionSetUuid = entryUuidOf(submissionSet, "SubmissionSet");
        requireUuidFormat(association.getSourceUuid(), "source of the submitted association");
        requireUuidFormat(association.getTargetUuid(), "target of the submitted association");
        if (submissionSetUuid.equals(association.getSourceUuid()) || submissionSetUuid.equals(association.getTargetUuid())) {
            throw new IllegalArgumentException("The submitted association must not reference the SubmissionSet");
        }
        if (association.getEntryUuid() == null) {
            association.assignEntryUuid();
        }
        var trigger = create(AssociationType.SUBMIT_ASSOCIATION, submissionSetUuid, association.getEntryUuid());
        return new SubmittedAssociation(trigger, association);
    }

    private static Association newVersionAssociation(SubmissionSet submissionSet, XDSMetaClass existing,
                                                     XDSMetaClass update, boolean associationPropagation,
                                                     String objectName) {
        var logicalUuid = Objects.requireNonNullElse(existing.getLogicalUuid(), existing.getEntryUuid());
        requireUuidFormat(logicalUuid, "logicalUUID of the existing " + objectName);
        if (!logicalUuid.equals(update.getLogicalUuid())) {
            throw new IllegalArgumentException("The new version of the " + objectName
                    + " must have the logicalUUID " + logicalUuid);
        }
        var updateEntryUuid = entryUuidOf(update, "new version of the " + objectName);
        if (updateEntryUuid.equals(logicalUuid) || updateEntryUuid.equals(existing.getEntryUuid())) {
            throw new IllegalArgumentException("The new version of the " + objectName + " needs its own entryUUID");
        }
        if (!Objects.equals(existing.getUniqueId(), update.getUniqueId())) {
            throw new IllegalArgumentException("Both versions of the " + objectName + " must have the same uniqueId");
        }
        var association = create(AssociationType.HAS_MEMBER, entryUuidOf(submissionSet, "SubmissionSet"), updateEntryUuid);
        association.setPreviousVersion(previousVersionOf(existing, objectName));
        association.setAssociationPropagation(associationPropagation);
        return association;
    }

    private static AvailabilityStatus currentStatusOf(XDSMetaClass existing, String objectName) {
        if (existing.getAvailabilityStatus() == null) {
            throw new IllegalArgumentException("The existing " + objectName + " has no availabilityStatus");
        }
        return existing.getAvailabilityStatus();
    }

    private static String previousVersionOf(XDSMetaClass existing, String objectName) {
        var versionName = existing.getVersion() == null ? null : existing.getVersion().getVersionName();
        if (versionName == null || !versionName.matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("The existing " + objectName
                    + " must have a positive version number, but has " + versionName);
        }
        return versionName;
    }

    private static Association create(AssociationType type, String sourceUuid, String targetUuid) {
        return new Association(type, new URN(UUID.randomUUID()).toString(), sourceUuid, targetUuid);
    }

    private static String entryUuidOf(XDSMetaClass object, String objectName) {
        if (object.getEntryUuid() == null) {
            throw new IllegalArgumentException("The " + objectName + " has no entryUUID");
        }
        return object.getEntryUuid();
    }

    private static String requireUuidFormat(String uuid, String objectName) {
        if (uuid == null || !uuid.startsWith(URN.UUID_PREFIX)) {
            throw new IllegalArgumentException("The " + objectName
                    + " is referenced as an existing object and needs an entryUUID in urn:uuid: format, but has " + uuid);
        }
        return uuid;
    }
}
