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
package org.openehealth.ipf.tutorials.xds.registry.search;

import org.openehealth.ipf.commons.ihe.xds.core.metadata.ObjectReference;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.RegistryObject;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;

import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * These projections turn the results of a stored query into the form the request asks for.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public final class ResultProjection {

    private ResultProjection() {
    }

    /**
     * Moves the given results of a query to the object references of the response, as a query with
     * return type {@code ObjectRef} asks for.
     *
     * @param results the documents, folders, submission sets or associations of the response
     */
    public static Consumer<QueryContext> toObjectRefs(Function<? super QueryContext, ? extends Collection<? extends RegistryObject>> results) {
        return context -> {
            var entries = results.apply(context);
            entries.forEach(entry -> context.getResp().getReferences().add(new ObjectReference(entry.getEntryUuid())));
            entries.clear();
        };
    }
}
