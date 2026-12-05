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
package org.openehealth.ipf.tutorials.xds.registry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.SampleData;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.ObjectReference;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.RegisterDocumentSet;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FetchQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.GetFoldersForDocumentQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.Query;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.QueryReturnType;
import org.openehealth.ipf.commons.ihe.xds.core.responses.Status;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.registry.store.InMemoryMetadataStore;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stored queries without a route around them. The end-to-end tests cover the queries one by one; these
 * show what the service adds around them.
 *
 * @author Christian Ohr
 */
class StoredQueryServiceTest {

    private final InMemoryMetadataStore store = new InMemoryMetadataStore();
    private final StoredQueryService storedQueries = new StoredQueryService();
    private RegisterDocumentSet registered;

    @BeforeEach
    void setUp() {
        storedQueries.setMetadataStore(store);
        var registry = new RegistryService();
        registry.setMetadataStore(store);
        registered = SampleData.createRegisterDocumentSet();
        registry.register(registered);
    }

    /** A query of several steps, from the document over its memberships to the folders. */
    @Test
    void getFoldersForDocumentFollowsTheMemberships() {
        var response = storedQueries.answer(request(foldersForDocument(), QueryReturnType.LEAF_CLASS), "anyone");

        assertEquals(Status.SUCCESS, response.getStatus());
        assertEquals(List.of(registered.getFolders().get(0).getEntryUuid()),
                response.getFolders().stream().map(XDSMetaClass::getEntryUuid).toList());
    }

    @Test
    void objectReferencesReplaceTheEntriesIfAskedFor() {
        var response = storedQueries.answer(request(foldersForDocument(), QueryReturnType.OBJECT_REF), "anyone");

        assertTrue(response.getFolders().isEmpty());
        assertEquals(List.of(registered.getFolders().get(0).getEntryUuid()),
                response.getReferences().stream().map(ObjectReference::getId).toList());
    }

    /** A query type the registry does not handle is refused, rather than answered with nothing. */
    @Test
    void anUnsupportedQueryIsRefused() {
        var exception = assertThrows(XDSMetaDataException.class,
                () -> storedQueries.answer(request(new FetchQuery(), QueryReturnType.LEAF_CLASS), "anyone"));
        assertEquals(ValidationMessage.UNKNOWN_QUERY_TYPE, exception.getValidationMessage());
    }

    private GetFoldersForDocumentQuery foldersForDocument() {
        var query = new GetFoldersForDocumentQuery();
        query.setUuid(registered.getDocumentEntries().get(0).getEntryUuid());
        return query;
    }

    private static QueryRegistry request(Query query, QueryReturnType returnType) {
        var request = new QueryRegistry(query);
        request.setReturnType(returnType);
        return request;
    }
}
