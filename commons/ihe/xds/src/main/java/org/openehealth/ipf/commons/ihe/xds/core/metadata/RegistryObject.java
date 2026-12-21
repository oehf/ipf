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
package org.openehealth.ipf.commons.ihe.xds.core.metadata;

import org.openehealth.ipf.commons.core.URN;
import org.openehealth.ipf.commons.ihe.xds.core.ExtraMetadataHolder;

import java.util.UUID;

/**
 * An object of the XDS metadata model that the registry identifies by its entryUUID and that has
 * an availabilityStatus. These are the DocumentEntries, Folders, and SubmissionSets (see
 * {@link XDSMetaClass}) and the Associations between them.
 *
 * @author Christian Ohr
 * @since 6.2
 */
public interface RegistryObject extends ExtraMetadataHolder {

    /**
     * @return the entryUUID. Within a submission, it may also be a symbolic id.
     */
    String getEntryUuid();

    /**
     * @param entryUuid the entryUUID. Within a submission, it may also be a symbolic id.
     */
    void setEntryUuid(String entryUuid);

    /**
     * @return the availabilityStatus. Associations received from a registry may have none, which
     *          ITI-57 interprets as Approved.
     */
    AvailabilityStatus getAvailabilityStatus();

    /**
     * @param availabilityStatus the availabilityStatus.
     */
    void setAvailabilityStatus(AvailabilityStatus availabilityStatus);

    /**
     * Assigns a new random entryUUID in <code>urn:uuid:</code> format.
     */
    default void assignEntryUuid() {
        setEntryUuid(new URN(UUID.randomUUID()).toString());
    }
}
