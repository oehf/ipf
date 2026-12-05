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
package org.openehealth.ipf.tutorials.xds.routes;

import lombok.Getter;
import lombok.Setter;
import org.apache.camel.builder.RouteBuilder;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.tutorials.xds.registry.RegistryService;
import org.openehealth.ipf.tutorials.xds.registry.StoredQueryService;

import java.util.Map;

import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti18RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti18ResponseValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti42RequestValidator;
import static org.openehealth.ipf.platform.camel.ihe.xds.XdsCamelValidators.iti42ResponseValidator;

/**
 * Routes of the document registry: Register Document Set (ITI-42) and Registry Stored Query (ITI-18). The
 * registry itself is the {@link RegistryService} and the {@link StoredQueryService}; the routes validate
 * and call them.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public class RegistryRouteBuilder extends RouteBuilder {

    @Getter @Setter
    private RegistryService registryService;

    @Getter @Setter
    private StoredQueryService storedQueryService;

    @Override
    public void configure() {
        errorHandler(noErrorHandler());

        // Register Document Set
        from("xds-iti42:xds-iti42?features=#loggingFeature")
            .process(iti42RequestValidator())
            .transform().body(RegisterDocumentSet.class, request ->
                registryService.register(request))
            .process(iti42ResponseValidator());

        // Registry Stored Query
        from("xds-iti18:xds-iti18?features=#loggingFeature")
            .process(iti18RequestValidator())
            .transform().body(QueryRegistry.class, (request, headers) ->
                    storedQueryService.answer(request, requestorOf(headers)))
            // This includes the check for RESULT_NOT_SINGLE_PATIENT
            .process(iti18ResponseValidator());
    }

    /**
     * Whoever the query arrived on behalf of. This tutorial has no security context, so everyone is the
     * same anonymous requestor unless a header says otherwise; a registry reads the subject of the SAML
     * assertion or JWT the transaction carries, and its entitlements are what the decision point decides
     * against.
     */
    static String requestorOf(Map<String, Object> headers) {
        return headers.get("requestor") instanceof String requestor ? requestor : "anonymous";
    }
}
