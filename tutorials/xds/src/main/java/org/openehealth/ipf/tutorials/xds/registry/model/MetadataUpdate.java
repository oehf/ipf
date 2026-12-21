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
package org.openehealth.ipf.tutorials.xds.registry.model;

import lombok.ToString;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Timestamp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An update holds the changes a submission makes to the registry. It is filled while the submission is
 * processed, and written at its end, all or nothing.
 * <p>
 * Collecting them first means that nothing is written until the whole submission was found valid, and
 * that a query never sees half of it. It also means that existing entries are never changed in place by
 * the processing: a document a submission replaces is deprecated, and a folder it adds to is updated, by
 * the store when it writes the update.
 *
 * @author Christian Ohr
 * @since 6.2
 */
@ToString
public class MetadataUpdate {

    private final List<RegistryObject> entries = new ArrayList<>();
    private final Map<String, AvailabilityStatus> statusChanges = new LinkedHashMap<>();
    private final Map<String, Timestamp> lastUpdateTimes = new LinkedHashMap<>();

    /**
     * Adds a new entry.
     *
     * @param entry a document entry, folder, submission set or association
     */
    public void add(RegistryObject entry) {
        entries.add(Objects.requireNonNull(entry, "entry"));
    }

    /**
     * Changes the availability status of an entry already in the registry.
     */
    public void changeStatus(String entryUuid, AvailabilityStatus status) {
        statusChanges.put(Objects.requireNonNull(entryUuid, "entryUuid"), Objects.requireNonNull(status, "status"));
    }

    /**
     * Sets the last update time of a folder already in the registry.
     */
    public void touch(String folderUuid, Timestamp lastUpdateTime) {
        lastUpdateTimes.put(Objects.requireNonNull(folderUuid, "folderUuid"),
                Objects.requireNonNull(lastUpdateTime, "lastUpdateTime"));
    }

    /** @return the new entries, in the order they were added */
    public List<RegistryObject> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    /** @return the new availability status of existing entries, by entry UUID */
    public Map<String, AvailabilityStatus> getStatusChanges() {
        return Collections.unmodifiableMap(statusChanges);
    }

    /** @return the new last update time of existing folders, by entry UUID */
    public Map<String, Timestamp> getLastUpdateTimes() {
        return Collections.unmodifiableMap(lastUpdateTimes);
    }
}
