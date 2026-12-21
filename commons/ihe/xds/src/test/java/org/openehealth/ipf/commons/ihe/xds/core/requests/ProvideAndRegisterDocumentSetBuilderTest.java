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

import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.ebxml.ebxml30.EbXMLFactory30;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AssigningAuthority;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;
import org.openehealth.ipf.commons.ihe.xds.core.transform.requests.ProvideAndRegisterDocumentSetTransformer;
import org.openehealth.ipf.commons.ihe.xds.core.validate.requests.ProvideAndRegisterDocumentSetRequestValidator;

import static org.junit.jupiter.api.Assertions.*;
import static org.openehealth.ipf.commons.ihe.xds.XDS.Interactions.ITI_41;

/**
 * Tests for {@link org.openehealth.ipf.commons.ihe.xds.core.requests.builder.ProvideAndRegisterDocumentSetBuilder}.
 */
public class ProvideAndRegisterDocumentSetBuilderTest {

    private final Identifiable patientId = new Identifiable("id3", new AssigningAuthority("1.3"));

    @Test
    public void supportiveBuilderCompletesPrepopulatedSubmissionSet() {
        var template = SampleData.createSubmissionSet(patientId);
        var documentEntry = SampleData.createDocumentEntry(patientId);
        documentEntry.setEntryUuid(null);
        documentEntry.setUniqueId(null);

        var request = ProvideAndRegisterDocumentSet.supportiveBuilderWith(submissionSet -> {
                    submissionSet.setSourceId(template.getSourceId());
                    submissionSet.setContentTypeCode(template.getContentTypeCode());
                    submissionSet.getAuthors().addAll(template.getAuthors());
                })
                .withDocument(new Document(documentEntry, SampleData.createDataHandler()))
                .build();

        var submissionSet = request.getSubmissionSet();
        assertEquals(patientId, submissionSet.getPatientId());
        assertEquals(template.getSourceId(), submissionSet.getSourceId());
        assertNotNull(submissionSet.getEntryUuid());
        assertNotNull(submissionSet.getUniqueId());
        assertNotNull(submissionSet.getSubmissionTime());
        assertEquals(1, request.getAssociations().size());
        assertEquals(submissionSet.getEntryUuid(), request.getAssociations().get(0).getSourceUuid());

        var ebXML = new ProvideAndRegisterDocumentSetTransformer(new EbXMLFactory30()).toEbXML(request);
        ProvideAndRegisterDocumentSetRequestValidator.getInstance().validate(ebXML, ITI_41);
    }
}
