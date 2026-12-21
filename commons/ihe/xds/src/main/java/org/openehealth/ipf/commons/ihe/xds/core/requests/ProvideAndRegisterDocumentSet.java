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
package org.openehealth.ipf.commons.ihe.xds.core.requests;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.SubmissionSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.builder.ProvideAndRegisterDocumentSetBuilder;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElementRef;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The data required for the Provide and register document set request.
 * <p>
 * All non-list members of this class are allowed to be <code>null</code>.
 * The lists are pre-created and can therefore never be <code>null</code>.
 * @author Jens Riemschneider
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "ProvideAndRegisterDocumentSet", propOrder = {
        "submissionSet", "folders", "documents", "associations"})
@XmlRootElement(name = "provideAndRegisterDocumentSet")
@EqualsAndHashCode(doNotUseGetters = true)
@ToString(doNotUseGetters = true)
public class ProvideAndRegisterDocumentSet implements Serializable {
    @Serial
    private static final long serialVersionUID = -746285879968609663L;
    
    @XmlElementRef
    @Getter @Setter private SubmissionSet submissionSet;
    @XmlElementRef
    @Getter private final List<Folder> folders = new ArrayList<>();
    @XmlElementRef
    @Getter private final List<Document> documents = new ArrayList<>();
    @XmlElementRef
    @Getter private final List<Association> associations = new ArrayList<>();
    @XmlAttribute
    @Getter @Setter private String targetHomeCommunityId;
    
    public static ProvideAndRegisterDocumentSetBuilder builderWith(SubmissionSet submissionSet) {
        return new ProvideAndRegisterDocumentSetBuilder(false, submissionSet);
    }

    /**
     * Provides a builder that generates missing attributes. It assigns the submission time of the
     * SubmissionSet, the uniqueIds and entryUUIDs of all submitted objects, and the HasMember
     * associations from the SubmissionSet to the submitted objects.
     * <p>
     * <b>Note:</b> {@code build()} writes the generated values into the SubmissionSet that is passed
     * in. Therefore, the same SubmissionSet must not be used for more than one request, because the
     * requests would then share the uniqueId of the SubmissionSet. Use
     * {@link #supportiveBuilderWith(Consumer)} to get a new SubmissionSet for each request.
     *
     * @param submissionSet the SubmissionSet of the submission.
     * @return a builder for a ProvideAndRegisterDocumentSet.
     */
    public static ProvideAndRegisterDocumentSetBuilder supportiveBuilderWith(SubmissionSet submissionSet) {
        return new ProvideAndRegisterDocumentSetBuilder(true, submissionSet);
    }

    /**
     * Provides a builder that creates a new SubmissionSet in each call of <code>build()</code>,
     * instead of modifying a SubmissionSet passed in by the caller.
     * <p>
     * The builder pre-populates the SubmissionSet with an entryUUID, a uniqueId, the current
     * submission time, and the patientId that all submitted DocumentEntries and Folders share.
     * The customizer then completes it, typically with the sourceId, the contentTypeCode, and
     * the authors, which only the submitting system knows. Apart from that, the builder behaves
     * like the one returned by {@link #supportiveBuilderWith(SubmissionSet)}.
     *
     * @param submissionSetCustomizer completes the pre-populated SubmissionSet.
     * @return a builder for a ProvideAndRegisterDocumentSet.
     * @since 6.2
     */
    public static ProvideAndRegisterDocumentSetBuilder supportiveBuilderWith(Consumer<SubmissionSet> submissionSetCustomizer) {
        return new ProvideAndRegisterDocumentSetBuilder(submissionSetCustomizer);
    }


}
