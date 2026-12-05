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
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps the parts of the tutorial where they belong, by what their compiled classes refer to:
 * <ul>
 *     <li>Only the route builders and their adapters in {@code routes} may use Camel. Everything else -- the
 *     model, the services, the searches, the store, the authorization -- is plain Java that can be tested
 *     without a Camel context.</li>
 *     <li>The repository holds documents only, and must not reach into the registry's metadata. Whether a
 *     submission is acceptable as far as metadata is concerned is for the registry to decide.</li>
 * </ul>
 *
 * @author Christian Ohr
 */
class ArchitectureTest {

    private static final Path ROOT = classes().resolve("org/openehealth/ipf/tutorials/xds");

    @Test
    void onlyTheRoutesUseCamel() throws IOException {
        var routes = ROOT.resolve("routes");
        assertEquals(List.of(), classesReferring("org/apache/camel/", file -> !file.startsWith(routes)),
                "Camel used outside the routes package");
        // the check itself must be able to see Camel, or it passes for the wrong reason
        assertTrue(refersTo(routes.resolve("RepositoryRouteBuilder.class"), "org/apache/camel/"),
                "the check does not find Camel at all");
    }

    @Test
    void theRepositoryDoesNotUseTheRegistrysMetadata() throws IOException {
        var repository = ROOT.resolve("repository");
        var metadataStore = "org/openehealth/ipf/tutorials/xds/store/MetadataStore";
        assertEquals(List.of(), classesReferring(metadataStore, file -> file.startsWith(repository)),
                "the repository uses the metadata store");
        assertTrue(refersTo(ROOT.resolve("store/InMemoryDataStore.class"), metadataStore),
                "the check does not find the metadata store at all");
    }

    /** @return the classes among those selected that refer to the given class or package */
    private static List<String> classesReferring(String internalName, Predicate<Path> selected) throws IOException {
        try (var files = Files.walk(ROOT)) {
            return files
                    .filter(file -> file.toString().endsWith(".class"))
                    .filter(selected)
                    .filter(file -> refersTo(file, internalName))
                    .map(ROOT::relativize)
                    .map(Path::toString)
                    .toList();
        }
    }

    /** A class refers to another through its constant pool, which holds the class name in internal form. */
    private static boolean refersTo(Path classFile, String internalName) {
        try {
            return new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1).contains(internalName);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path classes() {
        try {
            return Path.of(InMemoryDataStore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
