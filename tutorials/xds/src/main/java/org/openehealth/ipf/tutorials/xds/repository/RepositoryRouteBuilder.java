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
package org.openehealth.ipf.tutorials.xds.repository;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.Processor;
import org.apache.camel.builder.RouteBuilder;
import org.openehealth.ipf.commons.ihe.xds.core.requests.ProvideAndRegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RetrieveDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Response;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.tutorials.xds.repository.RepositoryService.Provided;

import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti41RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti41ResponseValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti43RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti43ResponseValidator;

/**
 * This route builder defines the routes of the document repository: Provide and Register Document Set
 * (ITI-41) and Retrieve Document Set (ITI-43). The repository itself is the {@link RepositoryService}; the
 * routes validate requests and responses, call it, and register the metadata of a submission with the
 * registry.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
@Slf4j
public class RepositoryRouteBuilder extends RouteBuilder {

    /**
     * The exchange property holding what the repository made of a submission while it is registered, so
     * that its documents can be removed again if the registry rejects it.
     */
    private static final String PROVIDED = "xdsTutorialProvided";

    @Getter @Setter
    private RepositoryService repositoryService;

    /**
     * The registry the repository registers the metadata of ITI-41 submissions with, as ITI-42 requests.
     * This tutorial is repository and registry in one, so by default it is the ITI-42 endpoint of this very
     * server; a repository that serves a separate registry points it there.
     */
    @Getter @Setter
    private String registryEndpoint = "xds-iti42://localhost:9091/xds-iti42?features=#loggingFeature";

    @Override
    public void configure() {
        errorHandler(noErrorHandler());

        // Provide and Register Document Set
        from("xds-iti41:xds-iti41?features=#loggingFeature")
            .process(iti41RequestValidator())
            .transform().body(ProvideAndRegisterDocumentSet.class, request ->
                repositoryService.provide(request))
            .setProperty(PROVIDED, body())
            .transform().body(Provided.class, Provided::registration)
            // The documents are stored before the registry has accepted the submission, so whatever goes
            // wrong after that must take them out again. This is a doTry block rather than onException,
            // because the route has no error handler that would apply onException clauses. The exception
            // still fails the transaction.
            // If the registry registered the submission but its response was lost, for example by a
            // timeout, the documents are removed although their metadata is registered. Retrieving them
            // then fails until the client submits them again. A production repository would rather keep
            // documents whose registration is uncertain, and reconcile them with the registry later.
            .doTry()
                .log(LoggingLevel.INFO, log, "Send to ITI-42 endpoint: " + registryEndpoint)
                .to(registryEndpoint)
                // A rejection by the registry arrives as a response, not as an exception, and is passed
                // on to the consumer as it is, after the documents of the rejected submission are removed.
                .process(removeStoredDocumentsIfRejected())
                .process(iti41ResponseValidator())
            .doCatch(Exception.class)
                .process(removeStoredDocuments())
                .process(exchange -> {
                    var e =  exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    throw e != null ? e : new RuntimeException("Exception caught");
                })
            .end();

        // Retrieve Document Set
        from("xds-iti43:xds-iti43?features=#loggingFeature")
            .process(iti43RequestValidator())
            .convertBodyTo(RetrieveDocumentSet.class)
            .transform().body(RetrieveDocumentSet.class, request ->
                repositoryService.retrieve(request))
            .process(iti43ResponseValidator());
    }

    /** Removes the documents of the submission if the registry answered with anything but a success. */
    private Processor removeStoredDocumentsIfRejected() {
        return exchange -> {
            if (exchange.getMessage().getMandatoryBody(Response.class).getStatus() != Status.SUCCESS) {
                removeStoredDocuments().process(exchange);
            }
        };
    }

    /** Removes the documents the submission in the {@link #PROVIDED} property stored, if it got that far. */
    private Processor removeStoredDocuments() {
        return exchange -> {
            var provided = exchange.getProperty(PROVIDED, Provided.class);
            if (provided != null) {
                repositoryService.remove(provided.storedDocuments());
            }
        };
    }
}
