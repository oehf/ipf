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
package org.openehealth.ipf.tutorials.xds.submission;

import jakarta.activation.DataHandler;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.model.SubmissionContext;
import org.openehealth.ipf.tutorials.xds.patient.DemoKnownPatients;
import org.openehealth.ipf.tutorials.xds.helper.ByteArrayDataSource;
import org.openehealth.ipf.tutorials.xds.helper.ContentUtils;
import org.openehealth.ipf.tutorials.xds.store.InMemoryDataStore;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The submission steps on the entries of a sample submission, without a registry or a route around them.
 *
 * @author Christian Ohr
 */
class SubmissionStepsTest {

    private final SubmissionContext submission = SubmissionContext.of(SampleData.createRegisterDocumentSet());

    /**
     * A symbolic entry UUID is replaced, and the replacement is remembered where the associations of the
     * same submission will look for it.
     */
    @Test
    void symbolicUuidsAreReplacedAndAssociationsFollowThem() {
        var documentEntry = submission.getDocumentEntries().get(0);
        var folder = submission.getFolders().get(0);
        SubmissionSteps.assignUuid(submission.withEntry(documentEntry));
        SubmissionSteps.assignUuid(submission.withEntry(folder));

        assertTrue(documentEntry.getEntryUuid().startsWith("urn:uuid:"));
        assertEquals(documentEntry.getEntryUuid(), submission.getUuidMap().get("document01"));

        var association = association("folder01", "document01");
        SubmissionSteps.changeAssociationUuids(submission.withEntry(association));

        assertEquals(folder.getEntryUuid(), association.getSourceUuid());
        assertEquals(documentEntry.getEntryUuid(), association.getTargetUuid());
    }

    @Test
    void aUuidIsKeptAndAnUnknownReferenceIsLeftAlone() {
        var documentEntry = submission.getDocumentEntries().get(0);
        documentEntry.setEntryUuid("urn:uuid:kept");
        SubmissionSteps.assignUuid(submission.withEntry(documentEntry));
        assertEquals("urn:uuid:kept", documentEntry.getEntryUuid());
        assertTrue(submission.getUuidMap().isEmpty());

        var association = association("urn:uuid:elsewhere", "urn:uuid:kept");
        SubmissionSteps.changeAssociationUuids(submission.withEntry(association));
        assertEquals("urn:uuid:elsewhere", association.getSourceUuid());
        assertEquals("urn:uuid:kept", association.getTargetUuid());
    }

    @Test
    void theStatusIsSetOnTheEntry() {
        var documentEntry = submission.getDocumentEntries().get(0);

        SubmissionSteps.status(AvailabilityStatus.DEPRECATED).accept(submission.withEntry(documentEntry));

        assertEquals(AvailabilityStatus.DEPRECATED, documentEntry.getAvailabilityStatus());
    }

    @Test
    void aFolderGetsAnUpdateTime() {
        Folder folder = submission.getFolders().get(0);
        folder.setLastUpdateTime((String) null);

        SubmissionSteps.updateTimeStamp(submission.withEntry(folder));

        assertNotNull(folder.getLastUpdateTime());
    }

    @Test
    void aSubmissionForAnUnknownPatientIsRejected() {
        var knownPatients = new DemoKnownPatients();
        knownPatients.setUnknownPatientIds(Set.of("unknown"));
        var check = SubmissionSteps.checkPatientKnownTo(knownPatients);

        check.accept(submission);

        submission.getSubmissionSet().getPatientId().setId("unknown");
        var exception = assertThrows(XDSMetaDataException.class, () -> check.accept(submission));
        assertEquals(ValidationMessage.UNKNOWN_PATIENT_ID, exception.getValidationMessage());
    }

    @Test
    void statedHashAndSizeMustMatchTheContent() {
        var provide = SubmissionContext.of(SampleData.createProvideAndRegisterDocumentSet());
        var document = provide.getDocuments().get(0);
        var documentEntry = document.getDocumentEntry();
        var context = provide.withEntry(document);

        documentEntry.setHash(null);
        documentEntry.setSize(null);
        SubmissionSteps.checkHashAndSize(context);

        documentEntry.setHash(ContentUtils.sha1(SampleData.createDataHandler()));
        documentEntry.setSize(ContentUtils.size(SampleData.createDataHandler()));
        SubmissionSteps.checkHashAndSize(context);

        documentEntry.setSize(documentEntry.getSize() + 1);
        assertRejected(ValidationMessage.INCORRECT_SIZE, context);

        documentEntry.setHash("0".repeat(40));
        assertRejected(ValidationMessage.INCORRECT_HASH, context);
    }

    /** The repository fills in what it is responsible for, and the content survives being read for it. */
    @Test
    void theRepositoryFillsInHashSizeAndItsIdAfterMakingTheContentReReadable() {
        var provide = SubmissionContext.of(SampleData.createProvideAndRegisterDocumentSet());
        var document = provide.getDocuments().get(0);
        var expected = ContentUtils.getContent(SampleData.createDataHandler());
        var context = provide.withEntry(document);

        SubmissionSteps.makeContentReReadable(context);
        SubmissionSteps.updateWithRepositoryData(context);

        DocumentEntry documentEntry = document.getDocumentEntry();
        assertEquals(ContentUtils.sha1(SampleData.createDataHandler()), documentEntry.getHash());
        assertEquals((long) expected.length, documentEntry.getSize());
        assertEquals(SubmissionSteps.REPOSITORY_UNIQUE_ID, documentEntry.getRepositoryUniqueId());
        assertArrayEquals(expected, ContentUtils.getContent(document.getContent(DataHandler.class)));
    }

    /** Staged entries are written only when the update is registered, and all of them at once. */
    @Test
    void stagedEntriesAreWrittenWhenRegistered() {
        var store = new InMemoryDataStore();
        var documentEntry = submission.getDocumentEntries().get(0);
        var folder = submission.getFolders().get(0);

        SubmissionSteps.stage(submission.withEntry(documentEntry));
        SubmissionSteps.stage(submission.withEntry(folder));
        assertTrue(store.getEntries().isEmpty());

        SubmissionSteps.registerIn(store).accept(submission);
        assertEquals(List.of(documentEntry, folder), store.getEntries());
    }

    /**
     * Deprecating a stored document and touching a stored folder change nothing until the update is
     * registered -- the processing of a submission never changes stored entries in place.
     */
    @Test
    void storedEntriesAreChangedOnlyWhenRegistered() {
        var store = new InMemoryDataStore();
        var stored = SampleData.createRegisterDocumentSet();
        var documentEntry = stored.getDocumentEntries().get(0);
        documentEntry.setAvailabilityStatus(AvailabilityStatus.APPROVED);
        var folder = stored.getFolders().get(0);
        folder.setLastUpdateTime((String) null);
        store.store(documentEntry);
        store.store(folder);

        SubmissionSteps.deprecate(submission.withEntry(documentEntry));
        SubmissionSteps.touch(submission.withEntry(folder));
        assertEquals(AvailabilityStatus.APPROVED, documentEntry.getAvailabilityStatus());
        assertNull(folder.getLastUpdateTime());

        SubmissionSteps.registerIn(store).accept(submission);
        assertEquals(AvailabilityStatus.DEPRECATED, documentEntry.getAvailabilityStatus());
        assertNotNull(folder.getLastUpdateTime());
    }

    /**
     * Only the documents a submission added are removed when it is rejected. A resubmitted document was
     * neither overwritten nor is it removed: it belongs to the submission that stored it first.
     */
    @Test
    void onlyTheDocumentsTheSubmissionAddedAreRemoved() {
        var store = new InMemoryDataStore();
        var earlier = SubmissionContext.of(SampleData.createProvideAndRegisterDocumentSet());
        var original = earlier.getDocuments().get(0);
        SubmissionSteps.storeDocumentIn(store).accept(earlier.withEntry(original));
        var originalContent = ContentUtils.getContent(store.get(original.getDocumentEntry().getUniqueId()));

        var provide = SampleData.createProvideAndRegisterDocumentSet();
        var resubmitted = provide.getDocuments().get(0);
        resubmitted.setContent(DataHandler.class, new DataHandler(new ByteArrayDataSource(
                "other content".getBytes(StandardCharsets.UTF_8), "text/plain")));
        var added = SampleData.createProvideAndRegisterDocumentSet().getDocuments().get(0);
        added.getDocumentEntry().setUniqueId("1.2.3.added");
        provide.getDocuments().add(added);
        var later = SubmissionContext.of(provide);
        later.getDocuments().forEach(document -> SubmissionSteps.storeDocumentIn(store).accept(later.withEntry(document)));
        assertEquals(List.of("1.2.3.added"), later.getStoredDocuments());

        SubmissionSteps.removeStoredDocumentsFrom(store).accept(later);

        assertArrayEquals(originalContent, ContentUtils.getContent(store.get(original.getDocumentEntry().getUniqueId())));
        assertThrows(IllegalArgumentException.class, () -> store.get("1.2.3.added"));
    }

    private static void assertRejected(ValidationMessage expected, SubmissionContext context) {
        var exception = assertThrows(XDSMetaDataException.class, () -> SubmissionSteps.checkHashAndSize(context));
        assertEquals(expected, exception.getValidationMessage());
    }

    private static Association association(String source, String target) {
        var association = new Association();
        association.setSourceUuid(source);
        association.setTargetUuid(target);
        return association;
    }
}
