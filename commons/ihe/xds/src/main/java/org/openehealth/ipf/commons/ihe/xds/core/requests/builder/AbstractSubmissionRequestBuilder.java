/*
 * Copyright 2020 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.openehealth.ipf.commons.ihe.xds.core.requests.builder;

import lombok.NonNull;
import org.openehealth.ipf.commons.core.URN;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationLabel;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Code;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Associations;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentRelationship;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Base class of the builders for submission requests, which consist of a SubmissionSet, Folders,
 * DocumentEntries, and Associations.
 * <p>
 * If the builder generates missing values, {@link #build()} assigns the missing uniqueIds and
 * entryUUIDs as well as the submission time of the SubmissionSet, and adds the missing SubmissionSet
 * HasMember associations.
 *
 * @param <T> the type of the concrete builder.
 * @param <R> the type of the request to build.
 * @param <D> the type of the submitted documents.
 */
@SuppressWarnings("unchecked")
abstract class AbstractSubmissionRequestBuilder<T extends AbstractSubmissionRequestBuilder<T, R, D>, R, D> {
    private final Function<List<DocumentEntry>, SubmissionSet> submissionSetProvider;
    private final boolean autoGenerate;
    private final Function<D, DocumentEntry> documentMapper;
    private final List<Folder> folders = new ArrayList<>();
    private final List<D> documents = new ArrayList<>();
    private final List<Association> associations = new ArrayList<>();
    private final List<Function<SubmissionSet, List<Association>>> deferredAssociations = new ArrayList<>();

    /**
     * Creates a builder that uses the given SubmissionSet in each call of {@link #build()}.
     * <p>
     * If <code>autoGenerate</code> is set, {@link #build()} writes the generated values into the
     * given SubmissionSet, so a builder created this way must not be used for more than one request.
     *
     * @param autoGenerate <code>true</code> if the builder shall assign missing identifiers and
     *                     associations.
     * @param submissionSet the SubmissionSet of the request.
     * @param documentMapper extracts the DocumentEntry from a submitted document.
     */
    public AbstractSubmissionRequestBuilder(boolean autoGenerate, @NonNull SubmissionSet submissionSet,
            Function<D, DocumentEntry> documentMapper) {
        this.autoGenerate = autoGenerate;
        this.submissionSetProvider = docEntries -> submissionSet;
        this.documentMapper = documentMapper;
    }

    /**
     * Creates a builder that creates a new SubmissionSet in each call of {@link #build()}. This
     * builder always assigns missing identifiers and associations.
     * <p>
     * The new SubmissionSet has an entryUUID, a uniqueId, and the current submission time. If all
     * submitted DocumentEntries and Folders have the same patientId, the SubmissionSet gets it as
     * well. The customizer then completes the SubmissionSet, for example with the sourceId, the
     * contentTypeCode, and the authors. It may also overwrite the pre-populated values.
     *
     * @param submissionSetCustomizer completes the pre-populated SubmissionSet.
     * @param documentMapper extracts the DocumentEntry from a submitted document.
     * @since 6.2
     */
    public AbstractSubmissionRequestBuilder(@NonNull Consumer<SubmissionSet> submissionSetCustomizer,
            Function<D, DocumentEntry> documentMapper) {
        this.autoGenerate = true;
        this.submissionSetProvider = docEntries ->
            prepopulatedSubmissionSet(docEntries, submissionSetCustomizer);
        this.documentMapper = documentMapper;
    }

    public T withDocument(D doc) {
        this.documents.add(doc);
        return (T) this;
    }

    public T withDocuments(List<D> docs) {
        this.documents.addAll(docs);
        return (T) this;
    }

    public T withFolder(Folder folder) {
        this.folders.add(folder);
        return (T) this;
    }

    public T withFolders(List<Folder> folders) {
        this.folders.addAll(folders);
        return (T) this;
    }

    /**
     * Adds an association as it is.
     * <p>
     * The association refers to its source and target by entryUUID, and nothing checks that its
     * type, direction, and slots fit the objects it connects. Prefer the builder methods that
     * express what the association means, such as {@link #withFolderMembership(Folder, DocumentEntry)},
     * {@link #withRelationship(DocumentRelationship, DocumentEntry, String)}, or the ITI-57 methods
     * of {@link UpdateDocumentSetBuilder}. For other kinds of associations, create them with
     * {@link Associations}.
     *
     * @param association the association.
     * @return this builder.
     */
    public T withAssociation(Association association) {
        this.associations.add(association);
        return (T) this;
    }

    /**
     * Adds associations as they are.
     * <p>
     * The associations refer to their sources and targets by entryUUID, and nothing checks that
     * their types, directions, and slots fit the objects they connect. Prefer the builder methods
     * that express what an association means, such as {@link #withFolderMembership(Folder, DocumentEntry)},
     * {@link #withRelationship(DocumentRelationship, DocumentEntry, String)}, or the ITI-57 methods
     * of {@link UpdateDocumentSetBuilder}. For other kinds of associations, create them with
     * {@link Associations}.
     *
     * @param associations the associations.
     * @return this builder.
     */
    public T withAssociations(List<Association> associations) {
        this.associations.addAll(associations);
        return (T) this;
    }

    /**
     * Makes a DocumentEntry a member of a Folder. This adds the Folder to DocumentEntry HasMember
     * association and the SubmissionSet HasMember association that refers to it.
     * <p>
     * The associations are created in {@link #build()}, so the Folder and the DocumentEntry may
     * still lack an entryUUID if this builder assigns them automatically. Neither object is added to
     * the submission by this method, because either of them may already be present in the receiving
     * actor.
     *
     * @param folder the Folder.
     * @param documentEntry the DocumentEntry.
     * @return this builder.
     * @since 6.2
     */
    public T withFolderMembership(@NonNull Folder folder, @NonNull DocumentEntry documentEntry) {
        return withDeferredAssociations(set ->
            Associations.folderMembership(set, folder, documentEntry).toList());
    }

    /**
     * Adds a document relationship from a submitted DocumentEntry to a DocumentEntry that is already
     * present in the receiving actor.
     * <p>
     * The association is created in {@link #build()}, so the source may still lack an entryUUID
     * if this builder assigns it automatically.
     *
     * @param relationship the kind of relationship.
     * @param source the submitted DocumentEntry.
     * @param targetUuid the entryUUID of the existing DocumentEntry in <code>urn:uuid:</code> format.
     * @return this builder.
     * @since 6.2
     */
    public T withRelationship(@NonNull DocumentRelationship relationship,
                              @NonNull DocumentEntry source,
                              @NonNull String targetUuid) {
        return withDeferredAssociations(set ->
            List.of(Associations.relationship(relationship, source, targetUuid)));
    }

    /**
     * Adds a document relationship from a submitted DocumentEntry to a DocumentEntry that is already
     * present in the receiving actor, and documents it with a code (associationDocumentation).
     * <p>
     * The association is created in {@link #build()}, so the source may still lack an entryUUID
     * if this builder assigns it automatically.
     *
     * @param relationship the kind of relationship.
     * @param source the submitted DocumentEntry.
     * @param targetUuid the entryUUID of the existing DocumentEntry in <code>urn:uuid:</code> format.
     * @param documentationCode the code that documents the relationship.
     * @return this builder.
     * @since 6.2
     */
    public T withRelationship(@NonNull DocumentRelationship relationship,
                              @NonNull DocumentEntry source,
                              @NonNull String targetUuid,
                              @NonNull Code documentationCode) {
        return withDeferredAssociations(set ->
            List.of(Associations.relationship(relationship, source, targetUuid, documentationCode)));
    }

    /**
     * Adds a document relationship between two DocumentEntries.
     * <p>
     * The association is created in {@link #build()}, so both DocumentEntries may still lack an
     * entryUUID if this builder assigns them automatically.
     *
     * @param relationship the kind of relationship.
     * @param source the submitted DocumentEntry.
     * @param target the related DocumentEntry.
     * @return this builder.
     * @since 6.2
     */
    public T withRelationship(@NonNull DocumentRelationship relationship,
                              @NonNull DocumentEntry source,
                              @NonNull DocumentEntry target) {
        return withDeferredAssociations(set ->
            List.of(Associations.relationship(relationship, source, target)));
    }

    /**
     * Adds a document relationship between two DocumentEntries, and documents it with a code
     * (associationDocumentation).
     * <p>
     * The association is created in {@link #build()}, so both DocumentEntries may still lack an
     * entryUUID if this builder assigns them automatically.
     *
     * @param relationship the kind of relationship.
     * @param source the submitted DocumentEntry.
     * @param target the related DocumentEntry.
     * @param documentationCode the code that documents the relationship.
     * @return this builder.
     * @since 6.2
     */
    public T withRelationship(@NonNull DocumentRelationship relationship,
                              @NonNull DocumentEntry source,
                              @NonNull DocumentEntry target,
                              @NonNull Code documentationCode) {
        return withDeferredAssociations(set ->
            List.of(Associations.relationship(relationship, source, target, documentationCode)));
    }

    /**
     * Registers associations that are created in {@link #build()}, after the entryUUIDs of the
     * submitted objects have been assigned.
     *
     * @param factory creates the associations for the SubmissionSet of this submission.
     * @return this builder.
     */
    protected T withDeferredAssociations(Function<SubmissionSet, List<Association>> factory) {
        this.deferredAssociations.add(factory);
        return (T) this;
    }

    /**
     * Returns objects that are not submitted, but whose patientId shall nevertheless be used for a
     * SubmissionSet that this builder creates. Subclasses override this method, for example for
     * existing objects whose availabilityStatus is changed.
     *
     * @return the objects. The default is an empty list.
     */
    protected List<XDSMetaClass> getAdditionalPatientIdSources() {
        return List.of();
    }

    /**
     * @return <code>true</code> if this builder assigns missing identifiers and associations.
     */
    protected boolean isAutoGenerate() {
        return autoGenerate;
    }

    abstract R doBuild(SubmissionSet submissionSet, List<Folder> folders, List<D> documents,
            List<Association> associations);

    /**
     * Builds the request. If this builder generates missing values, it assigns them before the
     * deferred associations are created, and adds the missing SubmissionSet HasMember associations
     * afterward.
     *
     * @return the request.
     */
    public R build() {
        var docEntries = documents.stream()
            .map(documentMapper)
            .toList();
        var submissionSet = submissionSetProvider.apply(docEntries);
        if (autoGenerate) {
            assignIdentifiers(submissionSet, docEntries);
        }
        var allAssociations = new ArrayList<>(associations);
        deferredAssociations.forEach(factory ->
            allAssociations.addAll(factory.apply(submissionSet)));
        if (autoGenerate) {
            addMissingHasMemberAssociations(submissionSet, docEntries, allAssociations);
        }
        return doBuild(submissionSet, folders, documents, allAssociations);
    }

    /**
     * Creates a new SubmissionSet with an entryUUID, a uniqueId, and the current submission time.
     * If all submitted DocumentEntries and Folders, together with the
     * {@linkplain #getAdditionalPatientIdSources() additional objects}, have the same patientId, the
     * SubmissionSet gets this patientId as well. Afterward, the customizer completes the
     * SubmissionSet, for example with the sourceId, the contentTypeCode, and the authors. It may
     * also overwrite the pre-populated values.
     *
     * @throws IllegalStateException if the objects have different patientIds.
     */
    private SubmissionSet prepopulatedSubmissionSet(List<DocumentEntry> docEntries,
                                                    Consumer<SubmissionSet> submissionSetCustomizer) {
        var submissionSet = new SubmissionSet();
        submissionSet.assignEntryUuid();
        submissionSet.assignUniqueId();
        submissionSet.setSubmissionTime(Timestamp.now());
        submissionSet.setPatientId(commonPatientId(docEntries));
        submissionSetCustomizer.accept(submissionSet);
        return submissionSet;
    }

    private Identifiable commonPatientId(List<DocumentEntry> docEntries) {
        var patientIds = Stream.of(docEntries, folders, getAdditionalPatientIdSources())
                .flatMap(List::stream)
                .map(XDSMetaClass::getPatientId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (patientIds.size() > 1) {
            throw new IllegalStateException("The SubmissionSet patientId cannot be derived, because the "
                    + "submitted objects have different patientIds");
        }
        return patientIds.stream()
            .findFirst()
            .orElse(null);
    }

    /**
     * Assigns the missing uniqueIds and entryUUIDs of the SubmissionSet, the Folders, and the
     * DocumentEntries, the missing entryUUIDs of the associations, and the missing submission time
     * of the SubmissionSet.
     */
    private void assignIdentifiers(SubmissionSet submissionSet, List<DocumentEntry> docEntries) {
        Stream.<List<? extends XDSMetaClass>>of(folders, docEntries, List.of(submissionSet))
                .flatMap(List::stream)
                .filter(metadata -> metadata.getUniqueId() == null)
                .forEach(XDSMetaClass::assignUniqueId);
        Stream.<List<? extends RegistryObject>>of(folders, docEntries, associations, List.of(submissionSet))
                .flatMap(List::stream)
                .filter(object -> object.getEntryUuid() == null)
                .forEach(RegistryObject::assignEntryUuid);
        assignDefault(submissionSet, SubmissionSet::getSubmissionTime, set ->
            set.setSubmissionTime(Timestamp.now()));
    }

    /**
     * Adds the SubmissionSet HasMember associations that are missing for the submitted
     * DocumentEntries, Folders, and Folder to DocumentEntry HasMember associations.
     */
    private void addMissingHasMemberAssociations(SubmissionSet submissionSet, List<DocumentEntry> docEntries,
                                                 List<Association> associations) {
        var submissionSetUuid = submissionSet.getEntryUuid();
        associations.addAll(docEntries.stream()
                .filter(metadata -> hasHasNoMemberAssociation(associations, submissionSetUuid, metadata.getEntryUuid()))
                .map(metadata -> createHasMemberAssociationWithOriginalLabel(submissionSetUuid, metadata.getEntryUuid()))
                .toList());
        associations.addAll(folders.stream()
                .filter(metadata -> hasHasNoMemberAssociation(associations, submissionSetUuid, metadata.getEntryUuid()))
                .map(metadata -> createHasMemberAssociation(submissionSetUuid, metadata.getEntryUuid()))
                .toList());
        // An association that a SubmitAssociation trigger refers to is already anchored in the
        // SubmissionSet, so it must not get an additional HasMember association.
        var submittedAssociationUuids = associations.stream()
                .filter(assoc -> AssociationType.SUBMIT_ASSOCIATION.equals(assoc.getAssociationType()))
                .map(Association::getTargetUuid)
                .collect(Collectors.toSet());
        associations.addAll(associations.stream()
                .filter(assoc -> AssociationType.HAS_MEMBER.equals(assoc.getAssociationType()))
                .filter(assoc -> !Objects.equals(assoc.getSourceUuid(), submissionSetUuid))
                .filter(assoc -> !submittedAssociationUuids.contains(assoc.getEntryUuid()))
                .filter(assoc -> hasHasNoMemberAssociation(associations, submissionSetUuid, assoc.getEntryUuid()))
                .map(assoc -> createHasMemberAssociation(submissionSetUuid, assoc.getEntryUuid()))
                .toList());
    }

    private static Association createHasMemberAssociationWithOriginalLabel(String submissionSetUuid, String entryUuid) {
        var assoc = createHasMemberAssociation(submissionSetUuid, entryUuid);
        assoc.setLabel(AssociationLabel.ORIGINAL);
        return assoc;
    }

    private static Association createHasMemberAssociation(String submissionSetUuid, String entryUuid) {
        return new Association(AssociationType.HAS_MEMBER, new URN(UUID.randomUUID()).toString(),
                submissionSetUuid, entryUuid);
    }

    private static boolean hasHasNoMemberAssociation(List<Association> associations, String sourceUuid,
                                                     String targetUuid) {
        return associations.stream()
            .noneMatch(assoc -> AssociationType.HAS_MEMBER.equals(assoc.getAssociationType())
                && Objects.equals(assoc.getSourceUuid(), sourceUuid)
                && Objects.equals(assoc.getTargetUuid(), targetUuid));
    }

    protected static <T> void assignDefault(T objectToCheck, Function<T, Object> nullCheck,
            Consumer<T> defaultAssignment) {
        if (nullCheck.apply(objectToCheck) == null) {
            defaultAssignment.accept(objectToCheck);
        }
    }

}
