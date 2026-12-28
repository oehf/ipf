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
import org.openehealth.ipf.tutorials.xds.registry.store.InMemoryMetadataStore;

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
 *     <li>Only the route builders may use Camel. Each lives next to the service it routes to, and everything
 *     else is plain Java that can be tested without a Camel context. That includes the model, the services,
 *     the searches, the store and the authorization.</li>
 *     <li>Registry and repository are separate IHE actors, and neither may refer to the other. They only
 *     meet over the wire: the repository registers the metadata of a submission with the registry through
 *     ITI-42, wherever that registry runs.</li>
 * </ul>
 *
 * @author Christian Ohr
 */
class ArchitectureTest {

    private static final Path ROOT = classes().resolve("org/openehealth/ipf/tutorials/xds");

    @Test
    void onlyTheRoutesUseCamel() throws IOException {
        assertEquals(List.of(), classesReferring("org/apache/camel/", file -> !isRouteBuilder(file)),
                "Camel used outside the route builders");
        // the check itself must be able to see Camel, or it passes for the wrong reason
        assertTrue(refersTo(ROOT.resolve("repository/RepositoryRouteBuilder.class"), "org/apache/camel/"),
                "the check does not find Camel at all");
    }

    @Test
    void registryAndRepositoryDoNotReferToEachOther() throws IOException {
        var registry = ROOT.resolve("registry");
        var repository = ROOT.resolve("repository");
        assertEquals(List.of(), classesReferring("org/openehealth/ipf/tutorials/xds/registry/", file -> file.startsWith(repository)),
                "the repository refers to the registry");
        assertEquals(List.of(), classesReferring("org/openehealth/ipf/tutorials/xds/repository/", file -> file.startsWith(registry)),
                "the registry refers to the repository");
        // the check itself must be able to see a reference within a domain, or it passes for the wrong reason
        assertTrue(refersTo(registry.resolve("RegistryService.class"), "org/openehealth/ipf/tutorials/xds/registry/store/"),
                "the check does not find references at all");
    }

    /** A route builder, or one of its nested classes such as a lambda's. */
    private static boolean isRouteBuilder(Path classFile) {
        return classFile.getFileName().toString().matches("\\w+RouteBuilder(\\$.*)?\\.class");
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
            return Path.of(InMemoryMetadataStore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
