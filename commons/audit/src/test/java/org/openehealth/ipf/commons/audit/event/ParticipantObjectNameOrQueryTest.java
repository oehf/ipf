/*
 * Copyright 2026 the original author or authors.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.openehealth.ipf.commons.audit.event;

import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.audit.AuditException;
import org.openehealth.ipf.commons.audit.codes.EventOutcomeIndicator;
import org.openehealth.ipf.commons.audit.codes.ParticipantObjectIdTypeCode;
import org.openehealth.ipf.commons.audit.codes.ParticipantObjectTypeCode;
import org.openehealth.ipf.commons.audit.codes.ParticipantObjectTypeCodeRole;
import org.openehealth.ipf.commons.audit.marshal.dicom.Current;
import org.openehealth.ipf.commons.audit.model.AuditMessage;
import org.openehealth.ipf.commons.audit.model.ParticipantObjectIdentificationType;
import org.openehealth.ipf.commons.audit.types.EventType;
import org.openehealth.ipf.commons.audit.unmarshal.dicom.DICOMAuditParser;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * CP-2399: a participant object has exactly one of ParticipantObjectName and ParticipantObjectQuery
 * (xs:choice in the DICOM audit message schema).
 */
class ParticipantObjectNameOrQueryTest {

    private static final DICOMAuditParser PARSER = new DICOMAuditParser();
    private static final byte[] QUERY = "patient.identifier=4711".getBytes(StandardCharsets.UTF_8);

    @Test
    void queryParticipantHasNoNameAndIsSchemaValid() {
        var message = queryBuilder()
                .addParticipantObjectIdentification(ParticipantObjectIdTypeCode.SearchCriteria, null, QUERY, null,
                        "query-id", ParticipantObjectTypeCode.System, ParticipantObjectTypeCodeRole.Query, null, null)
                .getMessage();

        var participant = message.getParticipantObjectIdentifications().get(0);
        assertNull(participant.getParticipantObjectName());
        assertSchemaValid(message);
    }

    @Test
    void participantWithoutQueryFallsBackToObjectIdAsName() {
        var message = queryBuilder()
                .addParticipantObjectIdentification(ParticipantObjectIdTypeCode.PatientNumber, null, null, null,
                        "4711", ParticipantObjectTypeCode.Person, ParticipantObjectTypeCodeRole.Patient, null, null)
                .getMessage();

        var participant = message.getParticipantObjectIdentifications().get(0);
        assertEquals("4711", participant.getParticipantObjectName());
        assertSchemaValid(message);
    }

    @Test
    void validateRejectsNameAndQuery() {
        var participant = new ParticipantObjectIdentificationType("query-id", ParticipantObjectIdTypeCode.SearchCriteria);
        participant.setParticipantObjectName("name");
        participant.setParticipantObjectQuery(QUERY);

        assertThrows(AuditException.class, participant::validate);
    }

    @Test
    void validateRejectsNeitherNameNorQuery() {
        var participant = new ParticipantObjectIdentificationType("query-id", ParticipantObjectIdTypeCode.SearchCriteria);

        assertThrows(AuditException.class, participant::validate);
    }

    private static QueryBuilder queryBuilder() {
        return new QueryBuilder(EventOutcomeIndicator.Success, EventType.of("ITI-18", "IHE Transactions", "Registry Stored Query"))
                .setAuditSource("source")
                .addActiveParticipant("user", null, null, true, null, "127.0.0.1");
    }

    private static void assertSchemaValid(AuditMessage message) {
        assertDoesNotThrow(message::validate);
        var xml = Current.INSTANCE.marshal(message, false);
        assertDoesNotThrow(() -> PARSER.parse(xml, true));
    }
}
