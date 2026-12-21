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
package org.openehealth.ipf.tutorials.xds;

import jakarta.activation.DataHandler;
import org.apache.cxf.transport.servlet.CXFServlet;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.ws.server.ServletServer;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Response;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.platform.camel.ihe.ws.StandardTestContainer;
import org.openehealth.ipf.tutorials.xds.repository.store.ContentUtils;
import org.openehealth.ipf.tutorials.xds.repository.store.DocumentStore;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A repository whose registry cannot be reached. The ITI-41 submission fails, and the documents it stored
 * are removed again, so that no document remains without registered metadata.
 *
 * @author Christian Ohr
 */
class UnreachableRegistryTest extends StandardTestContainer {

    @BeforeAll
    static void startServerWithUnreachableRegistry() {
        var port = ServletServer.getFreePort();
        System.setProperty("xds.port", String.valueOf(port));
        System.setProperty("xds.secure", "false");
        System.setProperty("xds.registryPort", String.valueOf(ServletServer.getFreePort()));
        startServer(new CXFServlet(), "unreachable-registry-context.xml", false, port);
    }

    @AfterAll
    static void clearRegistryPort() {
        System.clearProperty("xds.registryPort");
    }

    @Test
    void theDocumentsOfASubmissionTheRegistryDidNotReceiveAreRemoved() {
        var provide = SampleData.createProvideAndRegisterDocumentSet();
        var document = provide.getDocuments().get(0);
        var docEntry = document.getDocumentEntry();
        docEntry.getPatientId().setId(UUID.randomUUID().toString());
        docEntry.setUniqueId("1.2.55." + System.nanoTime());
        docEntry.setHash(ContentUtils.sha1(document.getContent(DataHandler.class)));
        docEntry.setSize(ContentUtils.size(document.getContent(DataHandler.class)));

        var response = send("xds-iti41://localhost:" + getPort() + "/xds-iti41", provide, Response.class);
        assertEquals(Status.FAILURE, response.getStatus(), response.toString());

        var documentStore = appContext.getBean("documentStore", DocumentStore.class);
        assertTrue(documentStore.get(docEntry.getUniqueId()).isEmpty());
    }
}
