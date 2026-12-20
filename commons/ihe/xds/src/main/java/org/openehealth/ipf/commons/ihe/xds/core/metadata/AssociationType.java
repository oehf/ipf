/*
 * Copyright 2009 the original author or authors.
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
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;

/**
 * Lists all types of associations between XDS metadata objects.
 * <p>
 * Depending on the type, an association connects SubmissionSets, Folders, DocumentEntries, or
 * other associations. ITI TF-3: 4.2.2 defines the HasMember association and the document
 * relationships, and the Update Document Set [ITI-57] transaction defines the trigger associations
 * UpdateAvailabilityStatus and SubmitAssociation. {@link Associations} creates associations of
 * these types with the source and target objects and slots that the specification allows.
 *
 * @author Jens Riemschneider
 */
@XmlType(name = "AssociationType")
@XmlEnum()
public enum AssociationType {
    /** The source DocumentEntry is an addendum to the target DocumentEntry. */
    @XmlEnumValue("APND") APPEND("urn:ihe:iti:2007:AssociationType:APND"),
    /** The source DocumentEntry replaces the target DocumentEntry. */
    @XmlEnumValue("RPLC") REPLACE("urn:ihe:iti:2007:AssociationType:RPLC"),
    /** The source DocumentEntry is a transformation of the target DocumentEntry. */
    @XmlEnumValue("XFRM") TRANSFORM("urn:ihe:iti:2007:AssociationType:XFRM"),
    /** The source DocumentEntry is a transformation that replaces the target DocumentEntry. */
    @XmlEnumValue("XFRM_RPLC") TRANSFORM_AND_REPLACE("urn:ihe:iti:2007:AssociationType:XFRM_RPLC"),
    /**
     * The target is a member of the source. The source is a SubmissionSet or a Folder. The target is
     * a DocumentEntry, a Folder, or a Folder to DocumentEntry HasMember association.
     */
    @XmlEnumValue("HasMember") HAS_MEMBER("urn:oasis:names:tc:ebxml-regrep:AssociationType:HasMember"),
    /** The source DocumentEntry is a digital signature of the target DocumentEntry. */
    @XmlEnumValue("signs") SIGNS("urn:ihe:iti:2007:AssociationType:signs"),
    /** The source Stable DocumentEntry is a snapshot of the target On-Demand DocumentEntry. */
    @XmlEnumValue("IsSnapshotOf") IS_SNAPSHOT_OF("urn:ihe:iti:2010:AssociationType:IsSnapshotOf"),
    /**
     * ITI-57 trigger association from the SubmissionSet that changes the availabilityStatus of the
     * target DocumentEntry, Folder, or association.
     */
    @XmlEnumValue("UpdateAvailabilityStatus") UPDATE_AVAILABILITY_STATUS("urn:ihe:iti:2010:AssociationType:UpdateAvailabilityStatus"),
    /**
     * ITI-57 trigger association from the SubmissionSet to a new association between objects that
     * are already present in the receiving actor.
     */
    @XmlEnumValue("SubmitAssociation") SUBMIT_ASSOCIATION("urn:ihe:iti:2010:AssociationType:SubmitAssociation"),
    /**
     * Non-standard ELGA association that marks an update of a DocumentEntry as not creating a
     * new version.
     */
    @XmlEnumValue("NonVersioningUpdate") NON_VERSIONING_UPDATE("urn:elga-bes:AssociationType:NonVersioningUpdate");

    @Getter
    private final String opcode30;

    AssociationType(String opcode30) {
        this.opcode30 = opcode30;
    }

    /**
     * <code>null</code>-safe version of {@link #getOpcode30()}.
     * @param type
     *          the type for which to get the opcode. Can be <code>null</code>.
     * @return the opcode or <code>null</code> if type was <code>null</code>.
     */
    public static String getOpcode30(AssociationType type) {
        return type != null ? type.getOpcode30() : null;
    }

    /**
     * Returns the association type that is represented by the given opcode.
     * <p>
     * This method looks up the opcode via the ebXML 3.0 representations.
     * @param opcode
     *          the string representation. Can be <code>null</code>.
     * @return the association type or <code>null</code> if the opcode was <code>null</code>.
     */
    public static AssociationType valueOfOpcode30(String opcode) {
        if (opcode == null) {
            return null;
        }

        for (var type : AssociationType.values()) {
            if (opcode.equals(type.getOpcode30())) {
                return type;
            }
        }

        throw new XDSMetaDataException(ValidationMessage.INVALID_ASSOCIATION_TYPE);
    }

    /**
     * @return <code>true</code> if the association contains a replacement.
     */
    public boolean isReplace() {
        return this == REPLACE || this == TRANSFORM_AND_REPLACE;
    }
}
