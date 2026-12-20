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
package org.openehealth.ipf.commons.ihe.xds.core.requests;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.ebxml.ebxml30.EbXMLFactory30;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssigningAuthority;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Version;
import org.openehealth.ipf.commons.ihe.xds.core.transform.requests.RegisterDocumentSetTransformer;
import org.openehealth.ipf.commons.ihe.xds.core.validate.requests.SubmitObjectsRequestValidator;

import static org.junit.jupiter.api.Assertions.*;
import static org.openehealth.ipf.commons.ihe.xds.XDS.Interactions.ITI_57;

/**
 * Tests for {@link org.openehealth.ipf.commons.ihe.xds.core.requests.builder.UpdateDocumentSetBuilder}.
 * The built requests are transformed to ebXML and checked with the ITI-57 request validator.
 */
public class UpdateDocumentSetBuilderTest {

    private static final String EXISTING_DOC_UUID = "urn:uuid:8ace0e1c-7dd9-47a0-9e7d-d673beb052e0";
    private static final String EXISTING_FOLDER_UUID = "urn:uuid:aa0da13b-51b0-4c2e-868c-cef8d7e1bc3d";
    private static final String OTHER_DOC_UUID = "urn:uuid:e0985823-dc50-45a5-a6c8-a11a829893bd";

    private final Identifiable patientId = new Identifiable("id3", new AssigningAuthority("1.3"));
    private SubmissionSet submissionSet;

    @BeforeEach
    public void setUp() {
        submissionSet = SampleData.createSubmissionSet(patientId);
        submissionSet.setEntryUuid(null);
        submissionSet.setUniqueId(null);
    }

    @Test
    public void newDocumentEntryVersion() {
        var existing = existingDocumentEntry();
        var update = SampleData.createDocumentEntry(patientId);
        update.setEntryUuid(null);
        update.setUniqueId(null);
        update.setComments(null);

        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withNewVersion(existing, update, false)
                .build();

        assertEquals(EXISTING_DOC_UUID, update.getLogicalUuid());
        assertEquals(existing.getUniqueId(), update.getUniqueId());
        assertNotNull(update.getEntryUuid());
        assertEquals(1, request.getAssociations().size(), "No additional HasMember association expected");
        var association = request.getAssociations().get(0);
        assertEquals(submissionSet.getEntryUuid(), association.getSourceUuid());
        assertEquals(update.getEntryUuid(), association.getTargetUuid());
        assertEquals("2", association.getPreviousVersion());
        assertEquals(Boolean.FALSE, association.getAssociationPropagation());
        validate(request);
    }

    @Test
    public void newFolderVersion() {
        var existing = SampleData.createFolder(patientId);
        existing.setEntryUuid(EXISTING_FOLDER_UUID);
        existing.setLogicalUuid(EXISTING_FOLDER_UUID);
        existing.setVersion(new Version("1"));
        var update = SampleData.createFolder(patientId);
        update.setEntryUuid(null);
        update.setUniqueId(null);

        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withNewVersion(existing, update, true)
                .build();

        assertEquals(1, request.getFolders().size());
        assertEquals(1, request.getAssociations().size());
        assertEquals("1", request.getAssociations().get(0).getPreviousVersion());
        validate(request);
    }

    @Test
    public void deprecateDocumentEntry() {
        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withAvailabilityStatusChange(EXISTING_DOC_UUID, AvailabilityStatus.APPROVED, AvailabilityStatus.DEPRECATED)
                .build();

        assertEquals(1, request.getAssociations().size());
        var association = request.getAssociations().get(0);
        assertEquals(AssociationType.UPDATE_AVAILABILITY_STATUS, association.getAssociationType());
        assertEquals(submissionSet.getEntryUuid(), association.getSourceUuid());
        validate(request);
    }

    @Test
    public void deprecateExistingDocumentEntryAndFolderMembership() {
        var existing = existingDocumentEntry();
        var folderMembership = new Association(AssociationType.HAS_MEMBER,
                "urn:uuid:3f1e6f4c-0c55-4b8e-9a43-6d2c1c1e9b1a", EXISTING_FOLDER_UUID, EXISTING_DOC_UUID);
        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withAvailabilityStatusChange(existing, AvailabilityStatus.DEPRECATED)
                .withAvailabilityStatusChange(folderMembership, AvailabilityStatus.DEPRECATED)
                .build();

        assertEquals(2, request.getAssociations().size());
        assertTrue(request.getAssociations().stream()
                .allMatch(association -> association.getOriginalStatus() == AvailabilityStatus.APPROVED));
        validate(request);
    }

    @Test
    public void submitAssociationBetweenExistingDocumentEntries() {
        var append = new Association(AssociationType.APPEND, null, OTHER_DOC_UUID, EXISTING_DOC_UUID);
        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withSubmittedAssociation(append)
                .build();

        assertEquals(2, request.getAssociations().size());
        validate(request);
    }

    @Test
    public void createsPrepopulatedSubmissionSetForEachBuild() {
        var template = SampleData.createSubmissionSet(patientId);
        var existing = existingDocumentEntry();
        var update = SampleData.createDocumentEntry(patientId);
        update.setEntryUuid(null);

        var builder = RegisterDocumentSet.updateBuilderWith(submissionSet -> {
                    submissionSet.setSourceId(template.getSourceId());
                    submissionSet.setContentTypeCode(template.getContentTypeCode());
                    submissionSet.getAuthors().addAll(template.getAuthors());
                })
                .withNewVersion(existing, update, true);
        var request = builder.build();

        var submissionSet = request.getSubmissionSet();
        assertEquals(patientId, submissionSet.getPatientId());
        assertEquals(template.getSourceId(), submissionSet.getSourceId());
        assertTrue(submissionSet.getEntryUuid().startsWith("urn:uuid:"));
        assertNotNull(submissionSet.getUniqueId());
        assertNotNull(submissionSet.getSubmissionTime());
        assertEquals(submissionSet.getEntryUuid(), request.getAssociations().get(0).getSourceUuid());
        validate(request);

        var secondRequest = builder.build();
        assertNotSame(submissionSet, secondRequest.getSubmissionSet());
        assertNotEquals(submissionSet.getUniqueId(), secondRequest.getSubmissionSet().getUniqueId());
    }

    @Test
    public void derivesPatientIdFromStatusChangeTargets() {
        var request = RegisterDocumentSet.updateBuilderWith(submissionSet -> submissionSet.setSourceId("1.2.3"))
                .withAvailabilityStatusChange(existingDocumentEntry(), AvailabilityStatus.DEPRECATED)
                .build();
        assertEquals(patientId, request.getSubmissionSet().getPatientId());
    }

    @Test
    public void rejectsDifferentPatientIdsForPrepopulatedSubmissionSet() {
        var otherPatientEntry = existingDocumentEntry();
        otherPatientEntry.setPatientId(new Identifiable("other", new AssigningAuthority("1.3")));
        var update = SampleData.createDocumentEntry(patientId);
        update.setEntryUuid(null);

        var builder = RegisterDocumentSet.updateBuilderWith(submissionSet -> submissionSet.setSourceId("1.2.3"))
                .withNewVersion(existingDocumentEntry(), update, true)
                .withAvailabilityStatusChange(otherPatientEntry, AvailabilityStatus.DEPRECATED);
        assertThrows(IllegalStateException.class, builder::build);
    }

    @Test
    public void submittedFolderMembershipGetsNoAdditionalHasMember() {
        var folderMembership = new Association(AssociationType.HAS_MEMBER, null, EXISTING_FOLDER_UUID, EXISTING_DOC_UUID);
        var request = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withSubmittedAssociation(folderMembership)
                .build();

        assertEquals(2, request.getAssociations().size(), "Expecting only the trigger and the submitted association");
        validate(request);
    }

    @Test
    public void rejectsNewVersionsWithoutPreviousVersion() {
        var update = SampleData.createDocumentEntry(patientId);
        update.setEntryUuid(OTHER_DOC_UUID);
        update.setLogicalUuid(EXISTING_DOC_UUID);
        var builder = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withDocument(update);
        assertThrows(IllegalStateException.class, builder::build);
    }

    @Test
    public void rejectsInitialVersions() {
        var builder = RegisterDocumentSet.updateBuilderWith(submissionSet)
                .withDocument(SampleData.createDocumentEntry(patientId));
        assertThrows(IllegalStateException.class, builder::build);
    }

    private DocumentEntry existingDocumentEntry() {
        var existing = SampleData.createDocumentEntry(patientId);
        existing.setEntryUuid(EXISTING_DOC_UUID);
        existing.setLogicalUuid(EXISTING_DOC_UUID);
        existing.setVersion(new Version("2"));
        return existing;
    }

    private static void validate(RegisterDocumentSet request) {
        var ebXML = new RegisterDocumentSetTransformer(new EbXMLFactory30()).toEbXML(request);
        SubmitObjectsRequestValidator.getInstance().validate(ebXML, ITI_57);
    }
}
