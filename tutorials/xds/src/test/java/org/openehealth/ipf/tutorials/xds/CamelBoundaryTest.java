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

import org.junit.jupiter.api.Test;
import org.openehealth.ipf.tutorials.xds.store.InMemoryDataStore;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps Camel where it belongs: only the route builders and their adapters in {@code routes} may use it.
 * Everything else -- the model, the searches, the submission steps, the store, the authorization -- is
 * plain Java that can be tested without a Camel context, and this test fails if that stops being true.
 *
 * @author Christian Ohr
 */
class CamelBoundaryTest {

    private static final String CAMEL = "org/apache/camel/";

    @Test
    void onlyTheRoutesUseCamel() throws IOException, URISyntaxException {
        var classes = Path.of(InMemoryDataStore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var root = classes.resolve("org/openehealth/ipf/tutorials/xds");
        var routes = root.resolve("routes");

        try (var files = Files.walk(root)) {
            var offenders = files
                    .filter(file -> file.toString().endsWith(".class"))
                    .filter(file -> !file.startsWith(routes))
                    .filter(CamelBoundaryTest::usesCamel)
                    .map(root::relativize)
                    .map(Path::toString)
                    .toList();
            assertEquals(List.of(), offenders, "Camel used outside the routes package");
        }
        // the check itself must be able to see Camel, or it passes for the wrong reason
        assertTrue(usesCamel(routes.resolve("RegRepProcessors.class")), "the check does not find Camel at all");
    }

    /** A class refers to another through its constant pool, which holds the class name in internal form. */
    private static boolean usesCamel(Path classFile) {
        try {
            return new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1).contains(CAMEL);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
