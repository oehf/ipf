package org.openehealth.ipf.commons.ihe.fhir.audit;

import ca.uhn.fhir.rest.server.servlet.ServletRequestDetails;
import org.easymock.EasyMock;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.audit.DefaultAuditContext;
import org.openehealth.ipf.commons.audit.codes.EventOutcomeIndicator;
import org.openehealth.ipf.commons.audit.marshal.dicom.Current;
import org.openehealth.ipf.commons.audit.unmarshal.dicom.DICOMAuditParser;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openehealth.ipf.commons.ihe.fhir.Constants.FHIR_REQUEST_DETAILS;

public class GenericFhirAuditStrategyTest {

    private final GenericFhirAuditStrategy classUnderTest = new GenericFhirAuditStrategy(false,
            EasyMock.mock(PatientIdExtractor.class));

    @Test
    public void enrichAuditDatasetFromRequestForNullRestOperationType() {
        GenericFhirAuditDataset auditDataset = classUnderTest.createAuditDataset();
        classUnderTest.enrichAuditDatasetFromRequest(auditDataset, classUnderTest,
                Collections.singletonMap(FHIR_REQUEST_DETAILS, new ServletRequestDetails()));
        assertNotNull(auditDataset);
    }

    @Test
    void makeAuditMessageForNullRestOperationType() {
        var auditContext = new DefaultAuditContext();
        var auditDataset = classUnderTest.createAuditDataset();
        classUnderTest.enrichAuditDatasetFromRequest(auditDataset, classUnderTest,
                Collections.singletonMap(FHIR_REQUEST_DETAILS, new ServletRequestDetails()));
        auditDataset.setEventOutcomeIndicator(EventOutcomeIndicator.MajorFailure);

        var auditMessages = classUnderTest.makeAuditMessage(auditContext, auditDataset);

        assertEquals(1, auditMessages.length);
        assertTrue(auditMessages[0].getEventIdentification().getEventTypeCode().isEmpty());
        var xml = Current.INSTANCE.marshal(auditMessages[0], false);
        assertDoesNotThrow(() -> new DICOMAuditParser().parse(xml, true));
    }

}
