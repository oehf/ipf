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
package org.openehealth.ipf.tutorials.xds.routes;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.LoggingLevel;
import org.apache.camel.Processor;
import org.apache.camel.builder.RouteBuilder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Association;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Document;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.requests.ProvideAndRegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Response;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.tutorials.xds.store.DocumentStore;
import org.openehealth.ipf.tutorials.xds.store.MetadataStore;
import org.openehealth.ipf.tutorials.xds.search.Search;
import org.openehealth.ipf.tutorials.xds.search.SearchResult;
import org.openehealth.ipf.tutorials.xds.model.SubmissionContext;
import org.openehealth.ipf.tutorials.xds.patient.DemoKnownPatients;
import org.openehealth.ipf.tutorials.xds.patient.KnownPatients;
import org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps;

import java.util.List;
import java.util.UUID;

import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.APPEND;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.HAS_MEMBER;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AssociationType.TRANSFORM;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.APPROVED;
import static org.openehealth.ipf.commons.ihe.xds.core.metadata.AvailabilityStatus.DEPRECATED;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet.supportiveBuilderWith;
import static org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage.DEPRECATED_OBJ_CANNOT_BE_TRANSFORMED;
import static org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage.FOLDER_PATIENT_ID_WRONG;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti41RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti42RequestValidator;
import static org.openehealth.ipf.tutorials.xds.routes.RegRepProcessors.entries;
import static org.openehealth.ipf.tutorials.xds.routes.RegRepProcessors.fail;
import static org.openehealth.ipf.tutorials.xds.routes.RegRepProcessors.withSubmission;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.checkPatientKnownTo;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.checkUniqueIn;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.isRegisteredIn;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.registerIn;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.removeStoredDocumentsFrom;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.reuseRegisteredIn;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.status;
import static org.openehealth.ipf.tutorials.xds.submission.SubmissionSteps.storeDocumentIn;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_ASSOCIATION_SOURCE;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_DOCUMENT_ENTRY;
import static org.openehealth.ipf.tutorials.xds.search.SearchResult.FOR_FOLDER;

/**
 * Route builder for ITI-41 and -42.
 * <p>
 * The message body is a {@link SubmissionContext} from the moment the request is validated. Most routes
 * split it into one context per entry and work on that entry.
 *
 * @author Jens Riemschneider
 */
@Slf4j
public class Iti4142RouteBuilder extends RouteBuilder {

    /**
     * The registry the repository forwards ITI-41 submissions to as ITI-42 requests. This tutorial is
     * repository and registry in one, so by default it is the ITI-42 endpoint of this very server; a
     * repository that serves a separate registry points it there.
     */
    @Getter @Setter
    private String registryEndpoint = "xds-iti42://localhost:9091/xds-iti42?features=#loggingFeature";

    /** The metadata of the registry. */
    @Getter @Setter
    private MetadataStore metadataStore;

    /** The documents of the repository. */
    @Getter @Setter
    private DocumentStore documentStore;

    /**
     * The patients the registry accepts submissions for. Defaulted so that the route works unconfigured; a
     * registry with a patient identity feed replaces it with one that knows the patients it was fed.
     */
    @Getter @Setter
    private KnownPatients knownPatients = new DemoKnownPatients();

    private <E, R> Search<SubmissionContext, E, R> search(SearchResult<E, R> result) {
        return Search.search(result, metadataStore);
    }

    /**
     * The exchange property holding the submission while the repository forwards it to the registry, so
     * that its documents can be removed again if the registry rejects it.
     */
    private static final String SUBMISSION = "xdsTutorialSubmission";

    @Override
    public void configure() {
        errorHandler(noErrorHandler());

        // Entry point for Provide and Register Document Set
        from("xds-iti41:xds-iti41?features=#loggingFeature")
            // The documents are stored before the registry has accepted the submission, so whatever goes
            // wrong from here on must take them out again. The exception still fails the transaction.
            .onException(Exception.class)
                .process(removeStoredDocuments())
            .end()
            // Validate and convert the request
            .process(iti41RequestValidator())
            .transform().body(ProvideAndRegisterDocumentSet.class, SubmissionContext::of)
            // Make the dataHandlers re-readable
            .to("direct:makeDocsReReadable")
            // Further validation based on the registry content
            .to("direct:checkForAssociationToDeprecatedObject",
                "direct:checkPatientIds",
                "direct:checkHashAndSize")
            // Store the documents first: a document without metadata is invisible, while metadata
            // pointing to a missing document would break retrieval
            .to("direct:storeDocs")
            .to("direct:updateDocEntriesFromProvide")
            .setProperty(SUBMISSION, body())
            .log(LoggingLevel.INFO, log, "Transform to RegisterDocumentSetRequest")
            // Transform to ITI-42 RegisterDocumentSet Request
            .transform().body(SubmissionContext.class, context -> supportiveBuilderWith(context.getSubmissionSet())
                    .withDocuments(context.getDocumentEntries())
                    .withFolders(context.getFolders())
                    .withAssociations(context.getAssociations())
                    .build())
            .log(LoggingLevel.INFO, log, "Send to ITI-42 endpoint: " + registryEndpoint)
            .to(registryEndpoint)
            // A rejection by the registry arrives as a response, not as an exception, and is passed on
            // to the consumer as it is -- after the documents of the rejected submission are removed
            .choice()
                .when().body(Response.class, response -> response.getStatus() != Status.SUCCESS)
                    .process(removeStoredDocuments())
            .end();

        // Entry point for Register Document Set
        from("xds-iti42:xds-iti42?features=#loggingFeature")
            // Validate and convert the request
            .process(iti42RequestValidator())
            .transform().body(RegisterDocumentSet.class, SubmissionContext::of)
            // Further validation based on the registry content
            .to(
                "direct:checkForAssociationToDeprecatedObject",
                "direct:checkPatientIds")
            .process(withSubmission(checkUniqueIn(metadataStore)))
            // Collect what the submission adds and changes. Nothing is written yet, so a failure on the way
            // leaves the registry as it was. The associations come last: they are redirected to the UUIDs
            // the other entries were assigned.
            .to(
                "direct:prepareDocEntries",
                "direct:prepareFolders",
                "direct:prepareSubmissionSet",
                "direct:prepareAssociations")
            // Write the submission, all or nothing
            .process(withSubmission(registerIn(metadataStore)))
            // Create success response, a new one per exchange
            .transform().body(body -> new Response(Status.SUCCESS));

        // Deprecated documents should not be transformed any further
        from("direct:checkForAssociationToDeprecatedObject")
            .split(entries(context -> context.getAssociations().stream()
                    .filter(association -> association.getAssociationType() == APPEND
                            || association.getAssociationType() == TRANSFORM)
                    .toList()))
            .process(withSubmission(search(FOR_DOCUMENT_ENTRY)
                    .byUuid(context -> context.entry(Association.class).getTargetUuid())
                    .havingStatus(DEPRECATED)
                    .into(SubmissionContext::getDeprecatedDocs)))
            .split(entries(SubmissionContext::getDeprecatedDocs))
            .process(fail(DEPRECATED_OBJ_CANNOT_BE_TRANSFORMED));

        // The registry must know the patient of the submission, and the stored entries the submission
        // refers to must belong to the same patient
        from("direct:checkPatientIds")
            .process(withSubmission(checkPatientKnownTo(knownPatients)))
            .process(withSubmission(search(FOR_DOCUMENT_ENTRY)
                    .byReferenced(SubmissionContext::getAssociations)
                    .withoutPatientId(context -> context.getSubmissionSet().getPatientId())
                    .into(SubmissionContext::getOtherPatientsEntries)))
            .process(withSubmission(search(FOR_FOLDER)
                    .byReferenced(SubmissionContext::getAssociations)
                    .withoutPatientId(context -> context.getSubmissionSet().getPatientId())
                    .into(SubmissionContext::getOtherPatientsEntries)))
            .split(entries(SubmissionContext::getOtherPatientsEntries))
            .process(fail(FOLDER_PATIENT_ID_WRONG));

        // Document submissions that specify a size and hash must have correct values
        from("direct:checkHashAndSize")
            .split(entries(SubmissionContext::getDocuments))
            .process(withSubmission(SubmissionSteps::checkHashAndSize));

        // Make documents re-readable, otherwise we lose the content of the stream after the first read
        from("direct:makeDocsReReadable")
            .split(entries(SubmissionContext::getDocuments))
            .process(withSubmission(SubmissionSteps::makeContentReReadable));

        // Put all documents in the store
        from("direct:storeDocs")
            .split(entries(SubmissionContext::getDocuments))
            .process(withSubmission(storeDocumentIn(documentStore)));

        // calculate hash + size
        from("direct:updateDocEntriesFromProvide")
            .split(entries(SubmissionContext::getDocuments))
            // Calculate some additional meta data values
            .process(withSubmission(SubmissionSteps::updateWithRepositoryData))
            .process(withSubmission(context -> context.setEntry(context.entry(Document.class).getDocumentEntry())));

        // Add all document entries
        from("direct:prepareDocEntries")
            .split(entries(SubmissionContext::getDocumentEntries))
            .choice()
                // A document submitted again is not registered twice; the submission refers to its entry
                .when().body(SubmissionContext.class, isRegisteredIn(metadataStore)::test)
                    .process(withSubmission(reuseRegisteredIn(metadataStore)))
                .otherwise()
                    .to("direct:prepareEntry")
            .end();

        // Add all folders
        from("direct:prepareFolders")
            .split(entries(SubmissionContext::getFolders))
            .process(withSubmission(SubmissionSteps::updateTimeStamp))
            .to("direct:prepareEntry");

        // Add the submission set
        from("direct:prepareSubmissionSet")
            .process(withSubmission(context -> context.setEntry(context.getSubmissionSet())))
            .to("direct:prepareEntry");

        // Finalizes a new entry and adds it to the update
        from("direct:prepareEntry")
            .process(withSubmission(status(APPROVED)))
            .process(withSubmission(SubmissionSteps::assignUuid))
            .process(withSubmission(SubmissionSteps::stage));

        // Add all associations, and what they imply for the entries already stored
        from("direct:prepareAssociations")
            .split(entries(SubmissionContext::getAssociations))
            .process(withSubmission(SubmissionSteps::assignUuid))
            .process(withSubmission(SubmissionSteps::changeAssociationUuids))
            .process(withSubmission(status(APPROVED)))
            .process(withSubmission(SubmissionSteps::stage))
            .to("direct:checkReplace", "direct:updateTime");

        // Replace associations must deprecate the replaced document and copy
        // the new document into all folders of the original one
        from("direct:checkReplace")
            .choice()
                .when().body(SubmissionContext.class,
                        context -> context.entry(Association.class).getAssociationType().isReplace())
                    .to("direct:copyFolderMembership", "direct:deprecateTargetDocs")
            .end();

        // Copy the new document into all folders of the original one
        from("direct:copyFolderMembership")
            .process(withSubmission(search(FOR_ASSOCIATION_SOURCE)
                    .havingMember()
                    .byTargetUuid(context -> context.entry(Association.class).getTargetUuid())
                    .into(SubmissionContext::getContainers)))
            .process(withSubmission(search(FOR_FOLDER)
                    .byUuids(SubmissionContext::getContainers)
                    .into(SubmissionContext::getFoldersContainingTarget)))
            .process(withSubmission(context -> context.setReplacingAssociation(context.entry(Association.class))))
            .split(entries(SubmissionContext::getFoldersContainingTarget))
            .process(withSubmission(SubmissionSteps::touch))
            .process(withSubmission(context -> context.setEntry(new Association(
                    HAS_MEMBER,
                    "urn:uuid:" + UUID.randomUUID(),
                    context.entry(Folder.class).getEntryUuid(),
                    context.getReplacingAssociation().getSourceUuid()))))
            .process(withSubmission(status(APPROVED)))
            .process(withSubmission(SubmissionSteps::stage));

        // Deprecate all replaced documents
        from("direct:deprecateTargetDocs")
            .process(withSubmission(search(FOR_DOCUMENT_ENTRY)
                    .byUuid(context -> context.entry(Association.class).getTargetUuid())
                    .into(SubmissionContext::getTargetDocs)))
            .split(entries(SubmissionContext::getTargetDocs))
            .to("direct:deprecateDocEntry");

        // Deprecate a single replaced document
        from("direct:deprecateDocEntry")
            .process(withSubmission(context ->
                    log.info("deprecating: {}", context.entry(DocumentEntry.class).getEntryUuid())))
            .process(withSubmission(SubmissionSteps::deprecate))
            // Any other transformation or addendum to the deprecated document must
            // be deprecated as well
            .process(withSubmission(search(FOR_ASSOCIATION_SOURCE)
                    .byTargetUuid(context -> context.entry(DocumentEntry.class).getEntryUuid())
                    .isOfTypes(List.of(TRANSFORM, APPEND))
                    .into(SubmissionContext::getTargetUuidsOfDeprecated)))
            .process(withSubmission(search(FOR_DOCUMENT_ENTRY)
                    .byUuids(SubmissionContext::getTargetUuidsOfDeprecated)
                    .into(SubmissionContext::getTargetsOfDeprecated)))
            .split(entries(SubmissionContext::getTargetsOfDeprecated))
            .to("direct:deprecateDocEntry");

        // Any stored folders the association adds to need an update of their time stamp. New folders of
        // the submission are not stored yet, and got theirs when they were prepared.
        from("direct:updateTime")
            .process(withSubmission(search(FOR_FOLDER)
                    .byUuid(context -> context.entry(Association.class).getSourceUuid())
                    .into(SubmissionContext::getRelatedFolders)))
            .split(entries(SubmissionContext::getRelatedFolders))
            .process(withSubmission(SubmissionSteps::touch));
    }

    /** Removes the documents the submission in the {@link #SUBMISSION} property stored, if it got that far. */
    private Processor removeStoredDocuments() {
        var remove = removeStoredDocumentsFrom(documentStore);
        return exchange -> {
            var context = exchange.getProperty(SUBMISSION, SubmissionContext.class);
            if (context == null && exchange.getIn().getBody() instanceof SubmissionContext body) {
                context = body;
            }
            if (context != null) {
                remove.accept(context);
            }
        };
    }
}
