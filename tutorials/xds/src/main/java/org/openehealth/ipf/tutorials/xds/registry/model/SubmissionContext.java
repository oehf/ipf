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

import lombok.Getter;
import lombok.ToString;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A submission context holds a submission while the registry processes it: the submitted entries, the
 * entry UUIDs they are registered under, and the changes the submission makes to the registry.
 *
 * @author Christian Ohr
 * @since 6.2
 */
@Getter
@ToString(of = "submissionSet")
public class SubmissionContext {

    private final SubmissionSet submissionSet;
    private final List<Folder> folders;
    private final List<DocumentEntry> documentEntries;
    private final List<Association> associations;

    /**
     * Maps the entry UUIDs of the submission to the {@code urn:uuid:} UUIDs they are registered under, so
     * that associations can be redirected to the registered entries: a symbolic entry UUID to the UUID
     * assigned to it, and the entry UUID of a document submitted again to that of its registered entry.
     */
    private final Map<String, String> uuidMap = new HashMap<>();

    /** The changes the submission makes to the registry, written at its end. */
    private final MetadataUpdate update = new MetadataUpdate();

    private SubmissionContext(SubmissionSet submissionSet, List<Folder> folders,
                              List<DocumentEntry> documentEntries, List<Association> associations) {
        this.submissionSet = submissionSet;
        this.folders = folders;
        this.documentEntries = documentEntries;
        this.associations = associations;
    }

    /**
     * @param request a Register Document Set
     * @return the context of the submission in the request
     */
    public static SubmissionContext of(RegisterDocumentSet request) {
        return new SubmissionContext(request.getSubmissionSet(), request.getFolders(),
                request.getDocumentEntries(), request.getAssociations());
    }
}
