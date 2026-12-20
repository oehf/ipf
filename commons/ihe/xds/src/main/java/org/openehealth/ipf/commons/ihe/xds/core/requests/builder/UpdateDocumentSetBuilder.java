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
package org.openehealth.ipf.commons.ihe.xds.core.requests.builder;

import lombok.NonNull;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Associations;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Builder for {@link RegisterDocumentSet} objects that are sent with the Update Document Set
 * [ITI-57] transaction.
 * <p>
 * Each method corresponds to one metadata operation of ITI-57 and adds the objects and
 * associations that this operation requires. The SubmissionSet HasMember associations of new
 * DocumentEntry and Folder versions carry the PreviousVersion and AssociationPropagation slots.
 * <p>
 * ITI-57 does not accept initial versions of DocumentEntries or Folders, so {@link #build()}
 * rejects DocumentEntries and Folders that have no logicalUUID or whose logicalUUID equals their
 * entryUUID. It also rejects DocumentEntries and Folders whose SubmissionSet HasMember association
 * has no PreviousVersion slot. Add new versions with the <code>withNewVersion</code> methods,
 * not with the inherited <code>withDocument</code> and <code>withFolder</code> methods.
 *
 * @author Christian Ohr
 * @since 6.2
 */
public class UpdateDocumentSetBuilder
        extends AbstractSubmissionRequestBuilder<UpdateDocumentSetBuilder, RegisterDocumentSet, DocumentEntry> {

    private final List<XDSMetaClass> statusChangeTargets = new ArrayList<>();

    public UpdateDocumentSetBuilder(boolean autoGenerate, SubmissionSet submissionSet) {
        super(autoGenerate, submissionSet, Function.identity());
    }

    /**
     * Creates a builder that creates a new, pre-populated SubmissionSet in each call of
     * {@link #build()} and lets the customizer complete it.
     *
     * @param submissionSetCustomizer completes the SubmissionSet, for example with the sourceId,
     *          the contentTypeCode, and the authors.
     * @since 6.2
     */
    public UpdateDocumentSetBuilder(Consumer<SubmissionSet> submissionSetCustomizer) {
        super(submissionSetCustomizer, Function.identity());
    }

    /**
     * Submits a new version of a DocumentEntry (ITI-57 Update DocumentEntry Metadata).
     * <p>
     * If this builder assigns identifiers automatically, a missing logicalUUID or uniqueId of the
     * new version is taken from the existing version.
     *
     * @param existing the current version of the DocumentEntry, as retrieved from the receiving actor.
     * @param update the new version of the DocumentEntry.
     * @param associationPropagation <code>true</code> if the receiving actor should copy the
     *          associations of the existing version to the new version.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withNewVersion(@NonNull DocumentEntry existing, @NonNull DocumentEntry update,
                                                   boolean associationPropagation) {
        inheritIdentity(existing, update);
        withDocument(update);
        return withDeferredAssociations(set ->
                List.of(Associations.newVersion(set, existing, update, associationPropagation)));
    }

    /**
     * Submits a new version of a Folder (ITI-57 Update Folder Metadata).
     * <p>
     * If this builder assigns identifiers automatically, a missing logicalUUID or uniqueId of the
     * new version is taken from the existing version.
     *
     * @param existing the current version of the Folder, as retrieved from the receiving actor.
     * @param update the new version of the Folder.
     * @param associationPropagation <code>true</code> if the receiving actor should copy the
     *          associations of the existing version to the new version.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withNewVersion(@NonNull Folder existing, @NonNull Folder update,
                                                   boolean associationPropagation) {
        inheritIdentity(existing, update);
        withFolder(update);
        return withDeferredAssociations(set ->
                List.of(Associations.newVersion(set, existing, update, associationPropagation)));
    }

    /**
     * Changes the availabilityStatus of a DocumentEntry, Folder, or Association that is already
     * present in the receiving actor (ITI-57 Update availabilityStatus operations).
     *
     * @param targetUuid the entryUUID of the object in <code>urn:uuid:</code> format.
     * @param originalStatus the current availabilityStatus of the object.
     * @param newStatus the availabilityStatus that the object shall have afterward.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withAvailabilityStatusChange(@NonNull String targetUuid,
                                                                 @NonNull AvailabilityStatus originalStatus,
                                                                 @NonNull AvailabilityStatus newStatus) {
        return withDeferredAssociations(set ->
                List.of(Associations.updateAvailabilityStatus(set, targetUuid, originalStatus, newStatus)));
    }

    /**
     * Changes the availabilityStatus of an existing DocumentEntry (ITI-57 Update DocumentEntry
     * availabilityStatus). The current availabilityStatus of the DocumentEntry is sent as the
     * expected original status.
     *
     * @param existing the DocumentEntry, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the DocumentEntry shall have afterward.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withAvailabilityStatusChange(@NonNull DocumentEntry existing,
                                                                 @NonNull AvailabilityStatus newStatus) {
        statusChangeTargets.add(existing);
        return withDeferredAssociations(set ->
                List.of(Associations.updateAvailabilityStatus(set, existing, newStatus)));
    }

    /**
     * Changes the availabilityStatus of an existing Folder (ITI-57 Update Folder
     * availabilityStatus). The current availabilityStatus of the Folder is sent as the expected
     * original status.
     *
     * @param existing the Folder, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the Folder shall have afterward.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withAvailabilityStatusChange(@NonNull Folder existing,
                                                                 @NonNull AvailabilityStatus newStatus) {
        statusChangeTargets.add(existing);
        return withDeferredAssociations(set ->
                List.of(Associations.updateAvailabilityStatus(set, existing, newStatus)));
    }

    /**
     * Deprecates or undeprecates an existing document relationship or Folder HasMember association
     * (ITI-57 Update Association availabilityStatus). The current availabilityStatus of the
     * association is sent as the expected original status.
     *
     * @param existing the association, as retrieved from the receiving actor.
     * @param newStatus the availabilityStatus that the association shall have afterward.
     * @return this builder.
     * @see Associations#updateAvailabilityStatus(SubmissionSet, Association, AvailabilityStatus)
     */
    public UpdateDocumentSetBuilder withAvailabilityStatusChange(@NonNull Association existing,
                                                                 @NonNull AvailabilityStatus newStatus) {
        return withDeferredAssociations(set ->
                List.of(Associations.updateAvailabilityStatus(set, existing, newStatus)));
    }

    /**
     * Submits an association between objects that are already present in the receiving actor
     * (ITI-57 Submit Associations).
     *
     * @param association the association. Its source and target must be in <code>urn:uuid:</code>
     *          format.
     * @return this builder.
     */
    public UpdateDocumentSetBuilder withSubmittedAssociation(@NonNull Association association) {
        return withDeferredAssociations(set -> Associations.submit(set, association).toList());
    }

    /**
     * Uses the existing DocumentEntries and Folders whose availabilityStatus is changed as
     * additional sources of the SubmissionSet patientId. The existing versions of updated objects
     * are not used, because an update may change the patientId.
     */
    @Override
    protected List<XDSMetaClass> getAdditionalPatientIdSources() {
        return statusChangeTargets;
    }

    @Override
    RegisterDocumentSet doBuild(SubmissionSet submissionSet, List<Folder> folders, List<DocumentEntry> documents,
                                List<Association> associations) {
        Stream.concat(folders.stream(), documents.stream())
                .filter(UpdateDocumentSetBuilder::isInitialVersion)
                .findFirst()
                .ifPresent(object -> {
                    throw new IllegalStateException("ITI-57 does not accept initial versions, but "
                            + object.getEntryUuid() + " has no logicalUUID of an existing object");
                });
        var versionedUuids = associations.stream()
                .filter(association -> association.getAssociationType() == AssociationType.HAS_MEMBER)
                .filter(association -> Objects.equals(association.getSourceUuid(), submissionSet.getEntryUuid()))
                .filter(association -> association.getPreviousVersion() != null)
                .map(Association::getTargetUuid)
                .collect(Collectors.toSet());
        Stream.concat(folders.stream(), documents.stream())
                .filter(object -> !versionedUuids.contains(object.getEntryUuid()))
                .findFirst()
                .ifPresent(object -> {
                    throw new IllegalStateException("The SubmissionSet HasMember association of "
                            + object.getEntryUuid() + " has no PreviousVersion slot. Add new versions with withNewVersion()");
                });
        var set = new RegisterDocumentSet();
        set.setSubmissionSet(submissionSet);
        set.getFolders().addAll(folders);
        set.getDocumentEntries().addAll(documents);
        set.getAssociations().addAll(associations);
        return set;
    }

    private void inheritIdentity(XDSMetaClass existing, XDSMetaClass update) {
        if (isAutoGenerate() && update.getLogicalUuid() == null) {
            update.setLogicalUuid(Objects.requireNonNullElse(existing.getLogicalUuid(), existing.getEntryUuid()));
        }
        if (isAutoGenerate() && update.getUniqueId() == null) {
            update.setUniqueId(existing.getUniqueId());
        }
    }

    private static boolean isInitialVersion(XDSMetaClass object) {
        return object.getLogicalUuid() == null || object.getLogicalUuid().equals(object.getEntryUuid());
    }
}
