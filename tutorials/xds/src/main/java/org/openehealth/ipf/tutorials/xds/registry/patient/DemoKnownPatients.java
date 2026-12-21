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

import lombok.Getter;
import lombok.Setter;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Identifiable;

import java.util.Set;

/**
 * This implementation knows every patient except those configured as unknown.
 * <p>
 * It stands in for the patient identity feed this tutorial does not have. A real registry knows only the
 * patients it was fed and rejects everything else; this one turns that around, so that the tutorial
 * accepts any patient a client makes up, while the {@link #setUnknownPatientIds unknown patient IDs}
 * still let the {@code XDSUnknownPatientId} error be demonstrated and tested.
 * <p>
 * Only the ID part of a patient ID is compared, not its assigning authority, which is enough for a
 * demonstration.
 *
 * @author Christian Ohr
 * @since 6.2
 */
public class DemoKnownPatients implements KnownPatients {

    /** The IDs of the patients this registry claims not to know. */
    @Getter @Setter
    private Set<String> unknownPatientIds = Set.of("1111111");

    @Override
    public boolean isKnown(Identifiable patientId) {
        return patientId != null && !unknownPatientIds.contains(patientId.getId());
    }
}
