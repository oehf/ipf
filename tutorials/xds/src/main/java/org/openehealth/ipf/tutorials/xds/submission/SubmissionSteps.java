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
package org.openehealth.ipf.tutorials.xds.submission;

import jakarta.activation.DataHandler;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.responses.ErrorCode;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Severity;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.commons.ihe.xds.core.XdsRuntimeException;
import org.openehealth.ipf.tutorials.xds.model.SubmissionContext;
import org.openehealth.ipf.tutorials.xds.patient.KnownPatients;
import org.openehealth.ipf.tutorials.xds.helper.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.helper.ContentUtils;
import org.openehealth.ipf.tutorials.xds.store.DocumentStore;
import org.openehealth.ipf.tutorials.xds.store.MetadataStore;
import org.openehealth.ipf.tutorials.xds.store.MetadataStore.Index;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static org.openehealth.ipf.tutorials.xds.model.MetadataEntries.entryUuidOf;
import static org.openehealth.ipf.tutorials.xds.model.MetadataEntries.setEntryUuid;
import static org.openehealth.ipf.tutorials.xds.model.MetadataEntries.setStatus;

/**
 * The steps a registry and repository take on the entries of a Provide and Register or Register
 * Document Set.
 * <p>
 * The registry steps write nothing. They collect the changes of the submission in its
 * {@link SubmissionContext#getUpdate() update}, which {@link #registerIn} writes at the end, all or nothing.
 * Stored entries a submission changes -- a document it replaces, a folder it adds to -- are therefore
 * never changed in place, but by the store when it writes the update.
 * <p>
 * Each step works on the {@link SubmissionContext#getEntry() entry} of a {@link SubmissionContext},
 * after the submission was split into one context per entry. Each says which kind of entry it expects, and
 * fails with a {@link ClassCastException} on any other. They are plain methods, or factories of
 * {@link Consumer}s where a step needs a parameter, and know nothing about Camel.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public final class SubmissionSteps {

    /** The unique ID of the repository of this tutorial. */
    public static final String REPOSITORY_UNIQUE_ID = "1.19.6.24.109.42.1";

    private SubmissionSteps() {
    }

    // ----- Registry

    /**
     * Checks that the registry knows the patient of the submission. Checking the submission set is enough:
     * the request validator already requires every entry of a submission to have its patient ID.
     *
     * @throws XDSMetaDataException with {@link ValidationMessage#UNKNOWN_PATIENT_ID} if it does not
     */
    public static Consumer<SubmissionContext> checkPatientKnownTo(KnownPatients knownPatients) {
        return context -> {
            if (!knownPatients.isKnown(context.getSubmissionSet().getPatientId())) {
                throw new XDSMetaDataException(ValidationMessage.UNKNOWN_PATIENT_ID);
            }
        };
    }

    /**
     * Checks the unique IDs and entry UUIDs of the submission against the registry. A unique ID identifies
     * one submission set, folder or document entry across all of them, and is answered with
     * {@code XDSDuplicateUniqueIdInRegistry} if it is taken (ITI TF-3: Table 4.2.4.1-2). The exception is a
     * document entry for a document already registered: the same document may be submitted again, as long
     * as it is identical, and is then {@link #reuseRegisteredIn reused}. One that differs in hash or size is
     * answered with {@code XDSNonIdenticalHash} or {@code XDSNonIdenticalSize}, one for another patient
     * with {@code XDSDuplicateUniqueIdInRegistry}. Symbolic entry UUIDs are replaced when the submission is registered and
     * cannot collide; {@code urn:uuid:} ones are kept and must be new.
     *
     * @throws XDSMetaDataException with {@link ValidationMessage#DIFFERENT_HASH_CODE_IN_RESUBMISSION} or
     *                              {@link ValidationMessage#DIFFERENT_SIZE_IN_RESUBMISSION}
     * @throws XdsRuntimeException  with {@link ErrorCode#DUPLICATE_UNIQUE_ID_IN_REGISTRY}
     */
    public static Consumer<SubmissionContext> checkUniqueIn(MetadataStore store) {
        return context -> {
            for (var documentEntry : context.getDocumentEntries()) {
                for (var registered : registered(store, Index.UNIQUE_ID, documentEntry.getUniqueId())) {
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
            }
            var others = new ArrayList<XDSMetaClass>(context.getFolders());
            others.add(context.getSubmissionSet());
            for (var entry : others) {
                if (!registered(store, Index.UNIQUE_ID, entry.getUniqueId()).isEmpty()) {
                    throw duplicate("unique ID", entry.getUniqueId());
                }
            }
            var entries = new ArrayList<Object>(others);
            entries.addAll(context.getDocumentEntries());
            entries.addAll(context.getAssociations());
            for (var entry : entries) {
                var entryUuid = entryUuidOf(entry);
                if (entryUuid == null || !entryUuid.startsWith("urn:uuid:")) {
                    continue;
                }
                for (var registered : registered(store, Index.ENTRY_UUID, entryUuid)) {
                    // a document submitted again may carry the entry UUID it was registered with
                    if (!(entry instanceof DocumentEntry documentEntry && registered instanceof DocumentEntry registeredEntry
                            && Objects.equals(documentEntry.getUniqueId(), registeredEntry.getUniqueId()))) {
                        throw duplicate("entry UUID", entryUuid);
                    }
                }
            }
        };
    }

    /**
     * @return whether the entry, a {@link DocumentEntry}, is for a document already in the registry -- which
     *         {@link #checkUniqueIn} has made sure is the identical document
     */
    public static Predicate<SubmissionContext> isRegisteredIn(MetadataStore store) {
        return context -> registeredDocument(store, context.entry(DocumentEntry.class).getUniqueId()).isPresent();
    }

    /**
     * Reuses the registered entry of a document submitted again, instead of registering it a second time:
     * the entry UUID of the submitted entry is redirected to the registered one in the
     * {@link SubmissionContext#getUuidMap() UUID map}, so that the associations of the submission point to
     * it. The submitted entry itself is not added to the update.
     */
    public static Consumer<SubmissionContext> reuseRegisteredIn(MetadataStore store) {
        return context -> {
            var documentEntry = context.entry(DocumentEntry.class);
            var registered = registeredDocument(store, documentEntry.getUniqueId()).orElseThrow(() ->
                    new IllegalStateException("Not registered: " + documentEntry.getUniqueId()));
            context.getUuidMap().put(documentEntry.getEntryUuid(), registered.getEntryUuid());
        };
    }

    /** Adds the entry, a new metadata entry, to the update of the submission. */
    public static void stage(SubmissionContext context) {
        context.getUpdate().add(context.getEntry());
    }

    /** Deprecates the entry, a stored {@link DocumentEntry} the submission replaces, with the update. */
    public static void deprecate(SubmissionContext context) {
        context.getUpdate().changeStatus(context.entry(DocumentEntry.class).getEntryUuid(), AvailabilityStatus.DEPRECATED);
    }

    /** Sets the last update time of the entry, a stored {@link Folder} the submission adds to, with the update. */
    public static void touch(SubmissionContext context) {
        context.getUpdate().touch(context.entry(Folder.class).getEntryUuid(), now());
    }

    /** Writes the update of the submission to the given store, all or nothing. */
    public static Consumer<SubmissionContext> registerIn(MetadataStore store) {
        return context -> store.register(context.getUpdate());
    }

    // ----- Repository

    /**
     * Stores the entry, a {@link Document}, in the given store, and remembers it as
     * {@link SubmissionContext#getStoredDocuments() stored by this submission} if it was not stored before.
     */
    public static Consumer<SubmissionContext> storeDocumentIn(DocumentStore store) {
        return context -> {
            var document = context.entry(Document.class);
            if (store.store(document)) {
                context.getStoredDocuments().add(document.getDocumentEntry().getUniqueId());
            }
        };
    }

    /**
     * Removes the documents this submission stored from the given store, as when the registry rejected it.
     * Documents that were stored before are left alone.
     */
    public static Consumer<SubmissionContext> removeStoredDocumentsFrom(DocumentStore store) {
        return context -> store.remove(context.getStoredDocuments());
    }

    // ----- New entries

    /** Sets the availability status of the entry, a new entry of the submission. */
    public static Consumer<SubmissionContext> status(AvailabilityStatus status) {
        return context -> setStatus(context.getEntry(), status);
    }

    /**
     * Replaces a symbolic entry UUID by a {@code urn:uuid:} UUID, remembering the replacement in the
     * {@link SubmissionContext#getUuidMap() UUID map}, so that {@link #changeAssociationUuids} can redirect
     * associations to it.
     */
    public static void assignUuid(SubmissionContext context) {
        var entryUuid = entryUuidOf(context.getEntry());
        if (!entryUuid.startsWith("urn:uuid:")) {
            var newEntryUuid = "urn:uuid:" + UUID.randomUUID();
            context.getUuidMap().put(entryUuid, newEntryUuid);
            setEntryUuid(context.getEntry(), newEntryUuid);
        }
    }

    /** Redirects the source and target of the {@link Association} to the UUIDs {@link #assignUuid} assigned. */
    public static void changeAssociationUuids(SubmissionContext context) {
        var association = context.entry(Association.class);
        var sourceUuid = context.getUuidMap().get(association.getSourceUuid());
        if (sourceUuid != null) {
            association.setSourceUuid(sourceUuid);
        }
        var targetUuid = context.getUuidMap().get(association.getTargetUuid());
        if (targetUuid != null) {
            association.setTargetUuid(targetUuid);
        }
    }

    /** Sets the last update time of the entry, a new {@link Folder} of the submission, to now. */
    public static void updateTimeStamp(SubmissionContext context) {
        context.entry(Folder.class).setLastUpdateTime(now());
    }

    // ----- Provided documents

    /**
     * Checks the hash and size the entry of the {@link Document} states against its content. Both are
     * optional in a Provide and Register; a value the submitter left out is filled in by
     * {@link #updateWithRepositoryData} instead.
     *
     * @throws XDSMetaDataException with {@link ValidationMessage#INCORRECT_HASH} or
     *                              {@link ValidationMessage#INCORRECT_SIZE} if a stated value is wrong
     */
    public static void checkHashAndSize(SubmissionContext context) {
        var document = context.entry(Document.class);
        var documentEntry = document.getDocumentEntry();
        var dataHandler = document.getContent(DataHandler.class);
        if (documentEntry.getHash() != null && !documentEntry.getHash().equalsIgnoreCase(ContentUtils.sha1(dataHandler))) {
            throw new XDSMetaDataException(ValidationMessage.INCORRECT_HASH);
        }
        if (documentEntry.getSize() != null && documentEntry.getSize() != ContentUtils.size(dataHandler)) {
            throw new XDSMetaDataException(ValidationMessage.INCORRECT_SIZE);
        }
    }

    /** Sets the metadata the repository is responsible for on the entry of the {@link Document}. */
    public static void updateWithRepositoryData(SubmissionContext context) {
        var document = context.entry(Document.class);
        var documentEntry = document.getDocumentEntry();
        var dataHandler = document.getContent(DataHandler.class);
        documentEntry.setHash(ContentUtils.sha1(dataHandler));
        documentEntry.setSize(ContentUtils.size(dataHandler));
        documentEntry.setRepositoryUniqueId(REPOSITORY_UNIQUE_ID);
    }

    /**
     * Reads the content of the {@link Document} into memory, so that it can be read more than once. The
     * content arrives as a stream, which the first reader would otherwise consume.
     */
    public static void makeContentReReadable(SubmissionContext context) {
        var document = context.entry(Document.class);
        var dataHandler = document.getContent(DataHandler.class);
        var content = ContentUtils.getContent(dataHandler);
        document.setContent(DataHandler.class,
                new DataHandler(new ByteArrayDataSource(content, dataHandler.getContentType())));
    }

    private static Timestamp now() {
        return new Timestamp(ZonedDateTime.now(), Timestamp.Precision.SECOND);
    }

    private static Optional<DocumentEntry> registeredDocument(MetadataStore store, String uniqueId) {
        return registered(store, Index.UNIQUE_ID, uniqueId).stream()
                .filter(DocumentEntry.class::isInstance)
                .map(DocumentEntry.class::cast)
                .findFirst();
    }

    private static List<Object> registered(MetadataStore store, Index index, Object key) {
        return key == null ? List.of() : store.search(Map.of(index, List.of(key)), entry -> true);
    }

    private static XdsRuntimeException duplicate(String what, String value) {
        return new XdsRuntimeException(ErrorCode.DUPLICATE_UNIQUE_ID_IN_REGISTRY,
                "The " + what + " " + value + " is already in the registry", Severity.ERROR, value);
    }
}
