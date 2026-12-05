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
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.APPEND;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.HAS_MEMBER;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.TRANSFORM;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.APPROVED;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.DEPRECATED;
import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;
import static org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries.entryUuidOf;
import static org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries.setEntryUuid;
import static org.openehealth.ipf.tutorials.xds.registry.model.MetadataEntries.setStatus;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.registry.search.SearchResult.FOR_FOLDER;

/**
 * The document registry's side of a Register Document Set (ITI-42): checks a submission against the
 * registry, works out what it adds and changes, and writes that all or nothing.
 * <p>
 * Nothing is written until the whole submission was found valid, so a failure on the way leaves the
 * registry as it was, and a query never sees half a submission. Entries already registered that a
 * submission changes -- a document it replaces, a folder it adds to -- are changed by the store when it
 * writes the {@link SubmissionContext#getUpdate() update}, never in place here.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
@Slf4j
public class RegistryService {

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
     *
     * @return a success; a submission the registry cannot accept fails with an exception instead, which
     *         the transaction reports as error
     * @throws XDSMetaDataException with the reason the submission was refused
     * @throws XdsRuntimeException  with {@link ErrorCode#DUPLICATE_UNIQUE_ID_IN_REGISTRY} if a unique ID or
     *                              entry UUID of the submission is taken
     */
    public Response register(RegisterDocumentSet request) {
        var submission = SubmissionContext.of(request);

        checkPatientKnown(submission);
        checkNoDeprecatedDocumentIsTransformed(submission);
        checkReferencedEntriesBelongToThePatient(submission);
        checkUnique(submission);

        // Collect what the submission adds and changes. The associations come last: they are redirected to
        // the UUIDs the other entries were assigned.
        submission.getDocumentEntries().forEach(documentEntry ->
            prepareDocumentEntry(submission, documentEntry));
        submission.getFolders().forEach(folder -> {
            folder.setLastUpdateTime(now());
            prepareNewEntry(submission, folder);
        });
        prepareNewEntry(submission, submission.getSubmissionSet());
        submission.getAssociations().forEach(association ->
            prepareAssociation(submission, association));

        metadataStore.register(submission.getUpdate());
        return new Response(SUCCESS);
    }

    // ----- Checks

    private void checkPatientKnown(SubmissionContext submission) {
        // the request validator already requires every entry of a submission to have its patient ID
        if (!knownPatients.isKnown(submission.getSubmissionSet().getPatientId())) {
            throw new XDSMetaDataException(ValidationMessage.UNKNOWN_PATIENT_ID);
        }
    }

    /** A deprecated document must not be appended to or transformed any further. */
    private void checkNoDeprecatedDocumentIsTransformed(SubmissionContext submission) {
        submission.getAssociations().forEach(association -> {
            var type = association.getAssociationType();
            if ((type == APPEND || type == TRANSFORM) && !search(FOR_DOCUMENT_ENTRY)
                .byUuid(c -> association.getTargetUuid())
                .havingStatus(DEPRECATED)
                .find(submission).isEmpty()) {
                throw new XDSMetaDataException(ValidationMessage.DEPRECATED_OBJ_CANNOT_BE_TRANSFORMED);
            }
        });
    }

    /** The registered documents and folders the submission refers to must belong to its patient. */
    private void checkReferencedEntriesBelongToThePatient(SubmissionContext submission) {
        var patientId = submission.getSubmissionSet().getPatientId();
        var otherPatientsDocuments = search(FOR_DOCUMENT_ENTRY)
                .byReferenced(SubmissionContext::getAssociations)
                .withoutPatientId(c -> patientId)
                .find(submission);
        var otherPatientsFolders = search(FOR_FOLDER)
                .byReferenced(SubmissionContext::getAssociations)
                .withoutPatientId(c -> patientId)
                .find(submission);
        if (!otherPatientsDocuments.isEmpty() || !otherPatientsFolders.isEmpty()) {
            throw new XDSMetaDataException(ValidationMessage.FOLDER_PATIENT_ID_WRONG);
        }
    }

    /**
     * Checks the unique IDs and entry UUIDs of the submission against the registry. A unique ID identifies
     * one submission set, folder or document entry across all of them, and is answered with
     * {@code XDSDuplicateUniqueIdInRegistry} if it is taken (ITI TF-3: Table 4.2.4.1-2). The exception is a
     * document entry for a document already registered: the same document may be submitted again, as long
     * as it is identical, and is then {@link #prepareDocumentEntry reused}. One that differs in hash or size
     * is answered with {@code XDSNonIdenticalHash} or {@code XDSNonIdenticalSize}, one for another patient
     * with {@code XDSDuplicateUniqueIdInRegistry}. Symbolic entry UUIDs are replaced when the submission is
     * registered and cannot collide; {@code urn:uuid:} ones are kept and must be new.
     */
    private void checkUnique(SubmissionContext submission) {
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
                .filter(entry -> isAssignedUuid(entryUuidOf(entry)))
                .filter(entry -> registered(Index.ENTRY_UUID, entryUuidOf(entry)).stream()
                        .anyMatch(registered -> !isSameDocument(entry, registered)))
                .findFirst()
                .ifPresent(entry -> {
                    throw duplicate("entry UUID", entryUuidOf(entry));
                });
    }

    /**
     * A document entry may repeat the unique ID of a registered one only if it is the identical document:
     * same patient, same hash, same size.
     */
    private static void checkSubmittedAgain(DocumentEntry documentEntry, Object registered) {
        if (!(registered instanceof DocumentEntry registeredEntry)
                || !Objects.equals(documentEntry.getPatientId(), registeredEntry.getPatientId())) {
            throw duplicate("unique ID", documentEntry.getUniqueId());
        }
        if (documentEntry.getHash() != null && !documentEntry.getHash().equalsIgnoreCase(registeredEntry.getHash())) {
            throw new XDSMetaDataException(ValidationMessage.DIFFERENT_HASH_CODE_IN_RESUBMISSION);
        }
        if (documentEntry.getSize() != null && !documentEntry.getSize().equals(registeredEntry.getSize())) {
            throw new XDSMetaDataException(ValidationMessage.DIFFERENT_SIZE_IN_RESUBMISSION);
        }
    }

    /** Symbolic entry UUIDs are replaced on registration; only a {@code urn:uuid:} one can collide. */
    private static boolean isAssignedUuid(String entryUuid) {
        return entryUuid != null && entryUuid.startsWith("urn:uuid:");
    }

    /** A document submitted again may carry the entry UUID it was registered with. */
    private static boolean isSameDocument(Object entry, Object registered) {
        return entry instanceof DocumentEntry documentEntry
                && registered instanceof DocumentEntry registeredEntry
                && Objects.equals(documentEntry.getUniqueId(), registeredEntry.getUniqueId());
    }

    // ----- What the submission adds and changes

    /**
     * A document submitted again is not registered twice: its entry UUID is redirected to the registered
     * entry, so that the associations of the submission point to that one. {@link #checkUnique} has made
     * sure it is the identical document.
     */
    private void prepareDocumentEntry(SubmissionContext submission, DocumentEntry documentEntry) {
        registeredDocument(documentEntry.getUniqueId()).ifPresentOrElse(
                registered -> submission.getUuidMap().put(documentEntry.getEntryUuid(), registered.getEntryUuid()),
                () -> prepareNewEntry(submission, documentEntry));
    }

    /** Approves a new entry, gives it its entry UUID, and adds it to the update. */
    private void prepareNewEntry(SubmissionContext submission, Object entry) {
        setStatus(entry, APPROVED);
        assignUuid(submission, entry);
        submission.getUpdate().add(entry);
    }

    /**
     * Adds an association, and what it implies for the registered entries: a replacement deprecates the
     * replaced document and takes over its folder memberships, and a folder an entry is added to gets a new
     * update time.
     */
    private void prepareAssociation(SubmissionContext submission, Association association) {
        assignUuid(submission, association);
        redirect(submission, association);
        setStatus(association, APPROVED);
        submission.getUpdate().add(association);
        if (association.getAssociationType().isReplace()) {
            copyFolderMembership(submission, association);
            search(FOR_DOCUMENT_ENTRY)
                    .byUuid(c -> association.getTargetUuid())
                    .find(submission)
                    .forEach(replaced -> deprecate(submission, replaced));
        }
        // New folders of the submission are not registered yet, and got their update time when prepared
        search(FOR_FOLDER)
                .byUuid(c -> association.getSourceUuid())
                .find(submission)
                .forEach(folder -> touch(submission, folder));
    }

    /** The replacing document becomes a member of every folder the replaced one is a member of. */
    private void copyFolderMembership(SubmissionContext submission, Association replacement) {
        var containerUuids = search(FOR_ASSOCIATION_SOURCE)
                .havingMember()
                .byTargetUuid(c -> replacement.getTargetUuid())
                .find(submission);
        search(FOR_FOLDER).byUuids(c -> containerUuids).find(submission).forEach(folder -> {
            touch(submission, folder);
            var membership = new Association(HAS_MEMBER, "urn:uuid:" + UUID.randomUUID(),
                    folder.getEntryUuid(), replacement.getSourceUuid());
            setStatus(membership, APPROVED);
            submission.getUpdate().add(membership);
        });
    }

    /** Deprecates a replaced document, and with it every transformation of and addendum to it. */
    private void deprecate(SubmissionContext submission, DocumentEntry documentEntry) {
        log.info("deprecating: {}", documentEntry.getEntryUuid());
        submission.getUpdate().changeStatus(documentEntry.getEntryUuid(), DEPRECATED);
        var dependentUuids = search(FOR_ASSOCIATION_SOURCE)
                .byTargetUuid(c -> documentEntry.getEntryUuid())
                .isOfTypes(List.of(TRANSFORM, APPEND))
                .find(submission);
        search(FOR_DOCUMENT_ENTRY)
                .byUuids(c -> dependentUuids)
                .find(submission)
                .forEach(dependent -> deprecate(submission, dependent));
    }

    private static void touch(SubmissionContext submission, Folder folder) {
        submission.getUpdate().touch(folder.getEntryUuid(), now());
    }

    /**
     * Replaces a symbolic entry UUID by a {@code urn:uuid:} UUID, remembering the replacement in the
     * {@link SubmissionContext#getUuidMap() UUID map}, so that associations can be redirected to it.
     */
    private static void assignUuid(SubmissionContext submission, Object entry) {
        var entryUuid = entryUuidOf(entry);
        if (!entryUuid.startsWith("urn:uuid:")) {
            var newEntryUuid = "urn:uuid:" + UUID.randomUUID();
            submission.getUuidMap().put(entryUuid, newEntryUuid);
            setEntryUuid(entry, newEntryUuid);
        }
    }

    /** Redirects the source and target of an association to the UUIDs the entries were registered with. */
    private static void redirect(SubmissionContext submission, Association association) {
        var uuidMap = submission.getUuidMap();
        association.setSourceUuid(uuidMap.getOrDefault(association.getSourceUuid(), association.getSourceUuid()));
        association.setTargetUuid(uuidMap.getOrDefault(association.getTargetUuid(), association.getTargetUuid()));
    }

    // ----- Helpers

    private <E, R> Search<SubmissionContext, E, R> search(SearchResult<E, R> result) {
        return Search.search(result, metadataStore);
    }

    private Optional<DocumentEntry> registeredDocument(String uniqueId) {
        return registered(Index.UNIQUE_ID, uniqueId).stream()
                .filter(DocumentEntry.class::isInstance)
                .map(DocumentEntry.class::cast)
                .findFirst();
    }

    private List<Object> registered(Index index, Object key) {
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
