package org.openehealth.ipf.commons.ihe.xds.core.requests;

import org.ietf.jgss.GSSException;
import org.ietf.jgss.Oid;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.ebxml.ebxml30.EbXMLFactory30;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationLabel;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Code;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentRelationship;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.LocalizedString;
import org.openehealth.ipf.commons.ihe.xds.core.transform.requests.RegisterDocumentSetTransformer;
import org.openehealth.ipf.commons.ihe.xds.core.validate.requests.SubmitObjectsRequestValidator;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.openehealth.ipf.commons.ihe.xds.XDS.Interactions.ITI_42;

public class RegisterDocumentSetBuilderTest {

    @Test
    public void supportiveBuilder() throws GSSException {
        var patientID = new Identifiable("id3", new Oid("1.3"));
        var submissionSet = SampleData.createSubmissionSet(patientID);
        submissionSet.setEntryUuid(null);
        submissionSet.setUniqueId(null);
        submissionSet.setSubmissionTime((String) null);
        var document = SampleData.createDocumentEntry(patientID);
        document.setEntryUuid(null);
        document.setUniqueId(null);
        var folder1 = SampleData.createFolder(patientID);
        folder1.setEntryUuid(null);
        folder1.setUniqueId(null);
        var folder2 = SampleData.createFolder(patientID);
        folder2.setEntryUuid("lol");
        folder2.setUniqueId("2.999.2.3.4");

        var registerDocuments = RegisterDocumentSet.supportiveBuilderWith(submissionSet)
                .withDocument(document).withFolders(List.of(folder1, folder2)).build();
        assertEquals(3, registerDocuments.getAssociations().size(), "Expecting 3 Association to be created");
        assertEquals(2, registerDocuments.getFolders().size());
        assertEquals(1, registerDocuments.getDocumentEntries().size());
        assertNotNull(submissionSet.getEntryUuid());
        assertNotNull(submissionSet.getSubmissionTime());
        assertNotNull(folder1.getEntryUuid());
        assertNotNull(document.getEntryUuid());
        assertNotNull(submissionSet.getUniqueId());
        assertNotNull(folder1.getUniqueId());
        assertNotNull(document.getUniqueId());
        assertEquals("lol", folder2.getEntryUuid());
        assertEquals("2.999.2.3.4", folder2.getUniqueId());
    }
    
    @Test
    public void basicBuilder() throws GSSException {
        var patientID = new Identifiable("id3", new Oid("1.3"));
        var submissionSet = SampleData.createSubmissionSet(patientID);
        submissionSet.setEntryUuid(null);
        submissionSet.setUniqueId(null);
        var document = SampleData.createDocumentEntry(patientID);
        document.setEntryUuid(null);
        document.setUniqueId(null);

        var registerDocuments = RegisterDocumentSet.builderWith(submissionSet)
                .withDocument(document).build();
        
        assertEquals(0, registerDocuments.getAssociations().size());
        assertNull(submissionSet.getEntryUuid());
        assertEquals(1, registerDocuments.getDocumentEntries().size());

    }

    @Test
    public void supportiveBuilderWithFolderMembershipAndRelationship() throws GSSException {
        var patientID = new Identifiable("id3", new Oid("1.3"));
        var submissionSet = SampleData.createSubmissionSet(patientID);
        submissionSet.setEntryUuid(null);
        var document = SampleData.createDocumentEntry(patientID);
        document.setEntryUuid(null);
        var folder = SampleData.createFolder(patientID);
        folder.setEntryUuid(null);
        var existingUuid = "urn:uuid:8ace0e1c-7dd9-47a0-9e7d-d673beb052e0";
        var documentationCode = new Code("code", new LocalizedString("display"), "scheme");

        var request = RegisterDocumentSet.supportiveBuilderWith(submissionSet)
                .withDocument(document)
                .withFolder(folder)
                .withFolderMembership(folder, document)
                .withRelationship(DocumentRelationship.APPEND, document, existingUuid, documentationCode)
                .build();

        // SS-DE, SS-FD, FD-DE, SS-HM, and APND
        assertEquals(5, request.getAssociations().size());
        var folderToDocument = request.getAssociations().stream()
                .filter(assoc -> folder.getEntryUuid().equals(assoc.getSourceUuid()))
                .findFirst().orElseThrow();
        assertEquals(document.getEntryUuid(), folderToDocument.getTargetUuid());
        assertEquals(1, request.getAssociations().stream()
                .filter(assoc -> folderToDocument.getEntryUuid().equals(assoc.getTargetUuid()))
                .count(), "Expecting exactly one SubmissionSet association for the Folder membership");
        var append = request.getAssociations().stream()
                .filter(assoc -> assoc.getAssociationType() == AssociationType.APPEND)
                .findFirst().orElseThrow();
        assertEquals(document.getEntryUuid(), append.getSourceUuid());
        assertEquals(existingUuid, append.getTargetUuid());
        assertEquals(documentationCode, append.getDocCode());
        assertEquals(1, request.getAssociations().stream()
                .filter(assoc -> assoc.getLabel() == AssociationLabel.ORIGINAL)
                .count());

        var ebXML = new RegisterDocumentSetTransformer(new EbXMLFactory30()).toEbXML(request);
        SubmitObjectsRequestValidator.getInstance().validate(ebXML, ITI_42);
    }

    @Test
    public void supportiveBuilderWithSubmissionSetCustomizer() throws GSSException {
        var patientID = new Identifiable("id3", new Oid("1.3"));
        var template = SampleData.createSubmissionSet(patientID);
        var document = SampleData.createDocumentEntry(patientID);
        document.setEntryUuid(null);
        var folder = SampleData.createFolder(patientID);
        folder.setEntryUuid(null);

        var request = RegisterDocumentSet.supportiveBuilderWith(submissionSet -> {
                    submissionSet.setSourceId(template.getSourceId());
                    submissionSet.setContentTypeCode(template.getContentTypeCode());
                })
                .withDocument(document)
                .withFolder(folder)
                .withFolderMembership(folder, document)
                .build();

        assertEquals(patientID, request.getSubmissionSet().getPatientId());
        // SS-DE, SS-FD, FD-DE, and SS-HM
        assertEquals(4, request.getAssociations().size());
        var ebXML = new RegisterDocumentSetTransformer(new EbXMLFactory30()).toEbXML(request);
        SubmitObjectsRequestValidator.getInstance().validate(ebXML, ITI_42);
    }

    @Test
    public void basicBuilderRequiresEntryUuidsForDeferredAssociations() throws GSSException {
        var patientID = new Identifiable("id3", new Oid("1.3"));
        var submissionSet = SampleData.createSubmissionSet(patientID);
        var document = SampleData.createDocumentEntry(patientID);
        var folder = SampleData.createFolder(patientID);
        folder.setEntryUuid(null);

        var builder = RegisterDocumentSet.builderWith(submissionSet)
                .withDocument(document)
                .withFolderMembership(folder, document);
        assertThrows(IllegalArgumentException.class, builder::build);
    }

}
