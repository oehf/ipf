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
package org.openehealth.ipf.tutorials.xds.registry.patient;

import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;

/**
 * This interface tells which patients the registry knows in its affinity domain.
 * <p>
 * An XDS registry accepts submissions only for patients it knows, and rejects any other with
 * {@code XDSUnknownPatientId}. It learns them from a Patient Identity Source, through a patient identity
 * feed such as ITI-8 (HL7v2) or ITI-44 (HL7v3), which this tutorial does not implement. A registry that
 * keeps the patients it was fed and answers from them here.
 *
 * @author Christian Ohr
 * @see DemoKnownPatients
 * @since 6.2
 */
@FunctionalInterface
public interface KnownPatients {

    /**
     * @param patientId the patient ID of a submission, in the affinity domain
     * @return whether the registry may accept documents for that patient
     */
    boolean isKnown(Identifiable patientId);
}
