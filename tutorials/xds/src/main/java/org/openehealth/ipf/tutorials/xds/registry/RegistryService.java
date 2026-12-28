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
package org.openehealth.ipf.tutorials.xds.registry;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.openehealth.ipf.commons.ihe.xds.core.XdsRuntimeException;
import org.openehealth.ipf.commons.core.URN;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Associations;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorCode;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Response;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Severity;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.model.SubmissionContext;
import org.openehealth.ipf.tutorials.xds.registry.patient.DemoKnownPatients;
import org.openehealth.ipf.tutorials.xds.registry.patient.KnownPatients;
import org.openehealth.ipf.tutorials.xds.registry.search.Search;
import org.openehealth.ipf.tutorials.xds.registry.search.SearchResult;
import org.openehealth.ipf.tutorials.xds.registry.store.MetadataStore;
import org.openehealth.ipf.tutorials.xds.registry.store.MetadataStore.Index;

import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.APPEND;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.REPLACE;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.TRANSFORM;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.TRANSFORM_AND_REPLACE;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.APPROVED;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.DEPRECATED;
import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_FOLDER;

/**
 * This service is the document registry's side of a Register Document Set (ITI-42). It checks a submission
 * against the registry, works out what the submission adds and changes, and writes that all or nothing.
 * <p>
 * Nothing is written until the whole submission was found valid, so a failure on the way leaves the
 * registry as it was, and a query never sees half a submission. Entries already registered that a
 * submission changes, such as a document it replaces or a folder it adds to, are changed by the store when
 * it writes the {@link SubmissionContext#getUpdate() update}, never in place here.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
@Slf4j
public class RegistryService {

    /** The document relationships that build on their target, which therefore must not be deprecated. */
    private static final Set<AssociationType> CHANGING_RELATIONSHIPS =
            Set.of(APPEND, REPLACE, TRANSFORM, TRANSFORM_AND_REPLACE);

    /** The metadata of the registry. */
    @Getter @Setter
    private MetadataStore metadataStore;

    /**
     * The patients the registry accepts submissions for. Defaulted so that the registry works unconfigured;
     * a registry with a patient identity feed replaces it with one that knows the patients it was fed.
     */
    @Getter @Setter
    private KnownPatients knownPatients = new DemoKnownPatients();

    /**
     * Registers the metadata of a submission.
     * <p>
     * A submission repeated identically is accepted and changes nothing, so that a client may safely send a
     * submission again whose response it did not receive. It is identical if its submission set is
     * registered for the same patient, and each of its folders, document entries and associations is
     * registered identically.
     * <p>
     * The checks read the store one search at a time, and the store writes the update without checking it
     * again. Two submissions registered at the same time may therefore both pass the checks, for example
     * with the same unique ID. This tutorial accepts that for simplicity. A production registry runs the
     * checks and the write in one transaction, or lets unique constraints of its database reject the
     * second write.
     *
     * @return a success; a submission the registry cannot accept fails with an exception instead, which
     *         the transaction reports as error
     * @throws XDSMetaDataException with the reason the submission was refused
     * @throws XdsRuntimeException  with {@link ErrorCode#DUPLICATE_UNIQUE_ID_IN_REGISTRY} if a unique ID or
     *                              entry UUID of the submission is taken
     */
    public Response register(RegisterDocumentSet request) {
        new Registration(SubmissionContext.of(request)).register();
        return new Response(SUCCESS);
    }

    /**
     * One submission being registered, and the registry as it sees it.
     */
    private class Registration {

        private final SubmissionContext submission;
        private final PendingMetadataView view;

        Registration(SubmissionContext submission) {
            this.submission = submission;
            this.view = new PendingMetadataView(metadataStore, submission.getUpdate());
        }

        void register() {
            checkPatientKnown();
            if (isRepeat()) {
                log.info("Submission set {} is registered already", submission.getSubmissionSet().getUniqueId());
                return;
            }
            checkReferencesAreResolved();
            checkNoDeprecatedDocumentIsChanged();
            checkReferencedEntriesBelongToThePatient();
            checkUnique();

            // Collect what the submission adds. The associations come last: they are redirected to the UUIDs
            // the other entries were assigned.
            submission.getDocumentEntries().forEach(this::prepareDocumentEntry);
            submission.getFolders().forEach(folder -> {
                folder.setLastUpdateTime(now());
                prepareNewEntry(folder);
            });
            prepareNewEntry(submission.getSubmissionSet());
            submission.getAssociations().forEach(this::prepareAssociation);

            // Then what the associations imply, now that every entry of the submission can be found. A
            // replacement may concern an addendum or a folder of the same submission.
            submission.getAssociations().forEach(this::applyAssociation);

            metadataStore.register(submission.getUpdate());
        }

        // ----- Checks

        private void checkPatientKnown() {
            // the request validator already requires every entry of a submission to have its patient ID
            if (!knownPatients.isKnown(submission.getSubmissionSet().getPatientId())) {
                throw new XDSMetaDataException(ValidationMessage.UNKNOWN_PATIENT_ID);
            }
        }

        /** Whether the submission is registered already, identically. */
        private boolean isRepeat() {
            var submissionSet = submission.getSubmissionSet();
            return isRegistered(SubmissionSet.class, submissionSet.getUniqueId(), submissionSet.getPatientId())
                    && submission.getFolders().stream()
                            .allMatch(folder -> isRegistered(Folder.class, folder.getUniqueId(), folder.getPatientId()))
                    && submission.getDocumentEntries().stream()
                            .allMatch(documentEntry -> registeredDocument(documentEntry.getUniqueId())
                                    .filter(registered -> isIdentical(documentEntry, registered))
                                    .isPresent())
                    && areAssociationsRegistered();
        }

        /**
         * Whether every association of the submission is registered already, with the same type and between
         * the same entries. The submission may use other entry UUIDs than the registry, so its entries are
         * matched to the registered ones by unique ID. Associations to associations, such as the one that
         * anchors a folder membership in the submission set, are matched after the associations they
         * point to.
         */
        private boolean areAssociationsRegistered() {
            var registeredUuids = registeredEntryUuids();
            var associationUuids = submission.getAssociations().stream()
                    .map(Association::getEntryUuid)
                    .collect(Collectors.toSet());
            var byTarget = submission.getAssociations().stream()
                    .collect(Collectors.partitioningBy(association -> associationUuids.contains(association.getTargetUuid())));
            return Stream.of(byTarget.get(false), byTarget.get(true))
                    .allMatch(associations -> matchRegistered(associations, registeredUuids));
        }

        /**
         * @return the registered entry UUIDs of the submission set, folders and document entries of the
         *         submission that are registered, by their entry UUIDs in the submission
         */
        private Map<String, String> registeredEntryUuids() {
            var registeredUuids = new HashMap<String, String>();
            Stream.of(List.of(submission.getSubmissionSet()), submission.getFolders(), submission.getDocumentEntries())
                    .flatMap(List::stream)
                    .forEach(entry -> registered(Index.UNIQUE_ID, entry.getUniqueId()).stream()
                            .findFirst()
                            .ifPresent(registered -> registeredUuids.put(entry.getEntryUuid(), registered.getEntryUuid())));
            return registeredUuids;
        }

        /**
         * Matches each association to a registered one, and adds the registered entry UUIDs of the matches
         * to the map, so that associations pointing to them can be matched next.
         *
         * @return whether every association has a registered match
         */
        private boolean matchRegistered(List<Association> associations, Map<String, String> registeredUuids) {
            var matches = associations.stream()
                    .map(association -> registeredAssociation(association, registeredUuids)
                            .map(registered -> Map.entry(association.getEntryUuid(), registered.getEntryUuid())))
                    .toList();
            if (matches.stream().anyMatch(Optional::isEmpty)) {
                return false;
            }
            matches.forEach(match -> registeredUuids.put(match.orElseThrow().getKey(), match.orElseThrow().getValue()));
            return true;
        }

        private Optional<Association> registeredAssociation(Association association, Map<String, String> registeredUuids) {
            var sourceUuid = registeredUuids.getOrDefault(association.getSourceUuid(), association.getSourceUuid());
            var targetUuid = registeredUuids.getOrDefault(association.getTargetUuid(), association.getTargetUuid());
            return metadataStore.search(Map.of(Index.SOURCE_UUID, List.of(sourceUuid), Index.TARGET_UUID, List.of(targetUuid)),
                            entry -> entry instanceof Association registered
                                    && registered.getAssociationType() == association.getAssociationType())
                    .stream()
                    .map(Association.class::cast)
                    .findFirst();
        }

        /**
         * Every association must refer to entries that are either in the submission or registered already.
         * Otherwise the registry answers with {@code UnresolvedReferenceException} (ITI TF-3: 4.2.2).
         */
        private void checkReferencesAreResolved() {
            var submittedUuids = Stream.of(List.of(submission.getSubmissionSet()), submission.getFolders(),
                            submission.getDocumentEntries(), submission.getAssociations())
                    .flatMap(List::stream)
                    .map(RegistryObject::getEntryUuid)
                    .collect(Collectors.toSet());
            submission.getAssociations().stream()
                    .flatMap(association -> Stream.of(association.getSourceUuid(), association.getTargetUuid()))
                    .filter(uuid -> !submittedUuids.contains(uuid))
                    .filter(uuid -> registered(Index.ENTRY_UUID, uuid).isEmpty())
                    .findFirst()
                    .ifPresent(uuid -> {
                        throw new XdsRuntimeException(ErrorCode.UNRESOLVED_REFERENCE_EXCEPTION,
                                "The entry " + uuid + " is neither in the submission nor in the registry",
                                Severity.ERROR, uuid);
                    });
        }

        /**
         * A deprecated document must not be replaced, transformed, or appended to any further. Only the
         * current version of a document can be the target of such a relationship.
         */
        private void checkNoDeprecatedDocumentIsChanged() {
            submission.getAssociations().stream()
                    .filter(association -> CHANGING_RELATIONSHIPS.contains(association.getAssociationType()))
                    .map(Association::getTargetUuid)
                    .filter(targetUuid -> !search(FOR_DOCUMENT_ENTRY)
                            .byUuid(c -> targetUuid)
                            .havingStatus(DEPRECATED)
                            .find(submission).isEmpty())
                    .findFirst()
                    .ifPresent(targetUuid -> {
                        throw new XdsRuntimeException(ErrorCode.REGISTRY_DEPRECATED_DOCUMENT_ERROR,
                                "The document " + targetUuid
                                        + " is deprecated and cannot be replaced, transformed, or appended to",
                                Severity.ERROR, targetUuid);
                    });
        }

        /** The registered documents and folders the submission refers to must belong to its patient. */
        private void checkReferencedEntriesBelongToThePatient() {
            var patientId = submission.getSubmissionSet().getPatientId();
            var otherPatientsDocuments = search(FOR_DOCUMENT_ENTRY)
                    .byReferenced(SubmissionContext::getAssociations)
                    .withoutPatientId(c -> patientId)
                    .find(submission);
            var otherPatientsFolders = search(FOR_FOLDER)
                    .byReferenced(SubmissionContext::getAssociations)
                    .withoutPatientId(c -> patientId)
                    .find(submission);
            if (!otherPatientsDocuments.isEmpty()) {
                throw new XDSMetaDataException(ValidationMessage.DOC_ENTRY_PATIENT_ID_WRONG);
            }
            if (!otherPatientsFolders.isEmpty()) {
                throw new XDSMetaDataException(ValidationMessage.FOLDER_PATIENT_ID_WRONG);
            }
        }

        /**
         * Checks the unique IDs and entry UUIDs of the submission against the registry. A unique ID identifies
         * one submission set, folder or document entry across all of them, and is answered with
         * {@code XDSDuplicateUniqueIdInRegistry} if it is taken (ITI TF-3: Table 4.2.4.1-2). The exception is a
         * document entry for a document already registered: the same document may be submitted again, as long
         * as it is identical, and is then {@link #prepareDocumentEntry reused}. One that differs in hash or
         * size is answered with {@code XDSNonIdenticalHash} or {@code XDSNonIdenticalSize}, one for another
         * patient with {@code XDSDuplicateUniqueIdInRegistry}. Symbolic entry UUIDs are replaced when the
         * submission is registered and cannot collide; {@code urn:uuid:} ones are kept and must be new.
         */
        private void checkUnique() {
            submission.getDocumentEntries().forEach(documentEntry ->
                    registered(Index.UNIQUE_ID, documentEntry.getUniqueId())
                            .forEach(registered -> checkSubmittedAgain(documentEntry, registered)));

            Stream.concat(submission.getFolders().stream(), Stream.of(submission.getSubmissionSet()))
                    .map(XDSMetaClass::getUniqueId)
                    .filter(uniqueId -> !registered(Index.UNIQUE_ID, uniqueId).isEmpty())
                    .findFirst()
                    .ifPresent(uniqueId -> {
                        throw duplicate("unique ID", uniqueId);
                    });

            Stream.of(submission.getFolders(), submission.getDocumentEntries(), submission.getAssociations(),
                            List.of(submission.getSubmissionSet()))
                    .flatMap(List::stream)
                    .filter(entry -> isAssignedUuid(entry.getEntryUuid()))
                    .filter(entry -> registered(Index.ENTRY_UUID, entry.getEntryUuid()).stream()
                            .anyMatch(registered -> !isSameDocument(entry, registered)))
                    .findFirst()
                    .ifPresent(entry -> {
                        throw duplicate("entry UUID", entry.getEntryUuid());
                    });
        }

        // ----- What the submission adds and changes

        /**
         * A document submitted again is not registered twice: its entry UUID is redirected to the registered
         * entry, so that the associations of the submission point to that one. {@link #checkUnique} has made
         * sure it is the identical document.
         */
        private void prepareDocumentEntry(DocumentEntry documentEntry) {
            registeredDocument(documentEntry.getUniqueId()).ifPresentOrElse(
                    registered -> submission.getUuidMap().put(documentEntry.getEntryUuid(), registered.getEntryUuid()),
                    () -> prepareNewEntry(documentEntry));
        }

        /** Approves a new entry, gives it its entry UUID, and adds it to the update. */
        private void prepareNewEntry(RegistryObject entry) {
            entry.setAvailabilityStatus(APPROVED);
            assignUuid(entry);
            submission.getUpdate().add(entry);
        }

        /** Approves an association, points it to the entries as registered, and adds it to the update. */
        private void prepareAssociation(Association association) {
            assignUuid(association);
            redirect(association);
            association.setAvailabilityStatus(APPROVED);
            submission.getUpdate().add(association);
        }

        /**
         * Applies what an association implies for the other entries: a replacement deprecates the replaced
         * document and takes over its folder memberships, and a folder an entry is added to gets a new update
         * time.
         */
        private void applyAssociation(Association association) {
            if (association.getAssociationType().isReplace()) {
                copyFolderMembership(association);
                search(FOR_DOCUMENT_ENTRY)
                        .byUuid(c -> association.getTargetUuid())
                        .find(submission)
                        .forEach(this::deprecate);
            }
            search(FOR_FOLDER)
                    .byUuid(c -> association.getSourceUuid())
                    .find(submission)
                    .forEach(this::touch);
        }

        /**
         * The replacing document becomes a member of every folder the replaced one is a member of. Like a
         * folder membership that a client submits, each one is anchored in the submission set by a HasMember
         * association of its own (ITI TF-3: 4.2.2.1.4).
         */
        private void copyFolderMembership(Association replacement) {
            var containerUuids = search(FOR_ASSOCIATION_SOURCE)
                    .havingMember()
                    .byTargetUuid(c -> replacement.getTargetUuid())
                    .find(submission);
            var alreadyContaining = search(FOR_ASSOCIATION_SOURCE)
                    .havingMember()
                    .byTargetUuid(c -> replacement.getSourceUuid())
                    .find(submission);
            var replacingDocument = search(FOR_DOCUMENT_ENTRY)
                    .byUuid(c -> replacement.getSourceUuid())
                    .find(submission)
                    .stream()
                    .findFirst()
                    .orElseThrow(() -> new XDSMetaDataException(ValidationMessage.SOURCE_UUID_NOT_FOUND));
            search(FOR_FOLDER).byUuids(c -> containerUuids).find(submission).stream()
                    .filter(folder -> !alreadyContaining.contains(folder.getEntryUuid()))
                    .forEach(folder -> {
                        touch(folder);
                        Associations.folderMembership(submission.getSubmissionSet(), folder, replacingDocument)
                                .toList()
                                .forEach(membership -> {
                                    membership.setAvailabilityStatus(APPROVED);
                                    submission.getUpdate().add(membership);
                                });
                    });
        }

        /** Deprecates a replaced document, and with it every transformation of and addendum to it. */
        private void deprecate(DocumentEntry documentEntry) {
            if (documentEntry.getAvailabilityStatus() == DEPRECATED) {
                return;
            }
            log.info("deprecating: {}", documentEntry.getEntryUuid());
            if (view.isPending(documentEntry)) {
                documentEntry.setAvailabilityStatus(DEPRECATED);
            } else {
                submission.getUpdate().changeStatus(documentEntry.getEntryUuid(), DEPRECATED);
            }
            var dependentUuids = search(FOR_ASSOCIATION_SOURCE)
                    .byTargetUuid(c -> documentEntry.getEntryUuid())
                    .isOfTypes(List.of(TRANSFORM, APPEND))
                    .find(submission);
            search(FOR_DOCUMENT_ENTRY)
                    .byUuids(c -> dependentUuids)
                    .find(submission)
                    .forEach(this::deprecate);
        }

        private void touch(Folder folder) {
            if (view.isPending(folder)) {
                folder.setLastUpdateTime(now());
            } else {
                submission.getUpdate().touch(folder.getEntryUuid(), now());
            }
        }

        /**
         * Replaces a symbolic entry UUID by a {@code urn:uuid:} UUID, remembering the replacement in the
         * {@link SubmissionContext#getUuidMap() UUID map}, so that associations can be redirected to it.
         */
        private void assignUuid(RegistryObject entry) {
            var symbolicUuid = entry.getEntryUuid();
            if (!isAssignedUuid(symbolicUuid)) {
                entry.assignEntryUuid();
                submission.getUuidMap().put(symbolicUuid, entry.getEntryUuid());
            }
        }

        /** Redirects the source and target of an association to the UUIDs the entries are registered with. */
        private void redirect(Association association) {
            var uuidMap = submission.getUuidMap();
            association.setSourceUuid(uuidMap.getOrDefault(association.getSourceUuid(), association.getSourceUuid()));
            association.setTargetUuid(uuidMap.getOrDefault(association.getTargetUuid(), association.getTargetUuid()));
        }

        /** A search in the registry as the submission sees it. */
        private <E extends RegistryObject, R> Search<SubmissionContext, E, R> search(SearchResult<E, R> result) {
            return Search.search(result, view);
        }
    }

    // ----- Helpers

    /**
     * A document entry may repeat the unique ID of a registered one only if it is the identical document:
     * same patient, same hash, same size.
     */
    private static void checkSubmittedAgain(DocumentEntry documentEntry, RegistryObject registered) {
        if (!(registered instanceof DocumentEntry registeredEntry)
                || !Objects.equals(documentEntry.getPatientId(), registeredEntry.getPatientId())) {
            throw duplicate("unique ID", documentEntry.getUniqueId());
        }
        if (!isSameHash(documentEntry, registeredEntry)) {
            throw new XDSMetaDataException(ValidationMessage.DIFFERENT_HASH_CODE_IN_RESUBMISSION);
        }
        if (!isSameSize(documentEntry, registeredEntry)) {
            throw new XDSMetaDataException(ValidationMessage.DIFFERENT_SIZE_IN_RESUBMISSION);
        }
    }

    private static boolean isIdentical(DocumentEntry documentEntry, DocumentEntry registered) {
        return Objects.equals(documentEntry.getPatientId(), registered.getPatientId())
                && isSameHash(documentEntry, registered)
                && isSameSize(documentEntry, registered);
    }

    /** A hash or size the submission leaves out does not differ. */
    private static boolean isSameHash(DocumentEntry documentEntry, DocumentEntry registered) {
        return documentEntry.getHash() == null || documentEntry.getHash().equalsIgnoreCase(registered.getHash());
    }

    private static boolean isSameSize(DocumentEntry documentEntry, DocumentEntry registered) {
        return documentEntry.getSize() == null || documentEntry.getSize().equals(registered.getSize());
    }

    /** Symbolic entry UUIDs are replaced on registration; only a {@code urn:uuid:} one can collide. */
    private static boolean isAssignedUuid(String entryUuid) {
        return entryUuid != null && entryUuid.startsWith(URN.UUID_PREFIX);
    }

    /** A document submitted again may carry the entry UUID it was registered with. */
    private static boolean isSameDocument(RegistryObject entry, RegistryObject registered) {
        return entry instanceof DocumentEntry documentEntry
                && registered instanceof DocumentEntry registeredEntry
                && Objects.equals(documentEntry.getUniqueId(), registeredEntry.getUniqueId());
    }

    private boolean isRegistered(Class<? extends XDSMetaClass> type, String uniqueId, Identifiable patientId) {
        return registered(Index.UNIQUE_ID, uniqueId).stream()
                .anyMatch(entry -> type.isInstance(entry) && Objects.equals(((XDSMetaClass) entry).getPatientId(), patientId));
    }

    private Optional<DocumentEntry> registeredDocument(String uniqueId) {
        return registered(Index.UNIQUE_ID, uniqueId).stream()
                .filter(DocumentEntry.class::isInstance)
                .map(DocumentEntry.class::cast)
                .findFirst();
    }

    /** @return the registered entries under the key, without what a submission adds */
    private List<RegistryObject> registered(Index index, Object key) {
        return key == null ? List.of() : metadataStore.search(Map.of(index, List.of(key)), entry -> true);
    }

    private static XdsRuntimeException duplicate(String what, String value) {
        return new XdsRuntimeException(ErrorCode.DUPLICATE_UNIQUE_ID_IN_REGISTRY,
                "The " + what + " " + value + " is already in the registry", Severity.ERROR, value);
    }

    private static Timestamp now() {
        return new Timestamp(ZonedDateTime.now(), Timestamp.Precision.SECOND);
    }
}
