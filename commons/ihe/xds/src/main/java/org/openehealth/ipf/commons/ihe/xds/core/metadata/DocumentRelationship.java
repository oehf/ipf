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

import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;

/**
 * Document relationships between two DocumentEntries as defined in ITI TF-3: 4.2.2.2.
 * <p>
 * This is the subset of {@link AssociationType} that may be passed to
 * {@link Associations#relationship(DocumentRelationship, DocumentEntry, String)}. IsSnapshotOf is
 * deliberately not included because it has its own source and target constraints, so it is created
 * with {@link Associations#snapshot(DocumentEntry, String)}.
 *
 * @author Christian Ohr
 * @since 6.2
 */
public enum DocumentRelationship {
    /** The source DocumentEntry is an addendum to the target DocumentEntry. */
    APPEND(AssociationType.APPEND),
    /** The source DocumentEntry replaces the target DocumentEntry, which is deprecated as a side effect. */
    REPLACE(AssociationType.REPLACE),
    /** The source DocumentEntry is a transformation of the target DocumentEntry. */
    TRANSFORM(AssociationType.TRANSFORM),
    /** The source DocumentEntry is a transformation that replaces the target DocumentEntry. */
    TRANSFORM_AND_REPLACE(AssociationType.TRANSFORM_AND_REPLACE),
    /** The source DocumentEntry is a digital signature of the target DocumentEntry. */
    SIGNS(AssociationType.SIGNS);

    @Getter
    private final AssociationType associationType;

    DocumentRelationship(AssociationType associationType) {
        this.associationType = associationType;
    }

    /**
     * Returns the document relationship that corresponds to the given association type.
     *
     * @param associationType the association type. Can be <code>null</code>.
     * @return the document relationship, or an empty optional if the association type is not a
     *          document relationship.
     */
    public static Optional<DocumentRelationship> of(AssociationType associationType) {
        return Arrays.stream(values())
                .filter(relationship -> relationship.associationType == associationType)
                .findFirst();
    }
}
