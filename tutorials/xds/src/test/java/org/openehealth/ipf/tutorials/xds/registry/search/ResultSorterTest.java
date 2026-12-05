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
package org.openehealth.ipf.tutorials.xds.registry.search;

import org.junit.jupiter.api.Test;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.DocumentEntry;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.Folder;
import org.openehealth.ipf.commons.ihe.xds.core.metadata.XDSMetaClass;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindDocumentsQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.FindFoldersQuery;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SortKey;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.SortOrder;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.StoredQuery;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.openehealth.ipf.commons.ihe.xds.core.responses.Status.SUCCESS;

/**
 * The ordering of a stored query's results, without a registry or a route around it.
 *
 * @author Christian Ohr
 */
class ResultSorterTest {

    @Test
    void ordersTheResultsAndReportsTheOrderAsHonored() {
        var sortOrder = new SortOrder(SortKey.descending("$XDSDocumentEntryUniqueId"));
        var context = context(new FindDocumentsQuery(), sortOrder);
        context.getResp().setDocumentEntries(entries(DocumentEntry::new, "1.1", "1.3", "1.2"));

        ResultSorter.sort(context);

        assertEquals(List.of("1.3", "1.2", "1.1"), uniqueIds(context.getResp().getDocumentEntries()));
        assertEquals(sortOrder, context.getResp().getHonoredSortOrder());
    }

    /**
     * Each kind of object is ordered by its own attribute names: a folder order leaves the documents of the
     * same response untouched.
     */
    @Test
    void ordersEachKindByItsOwnAttributes() {
        var context = context(new FindFoldersQuery(), new SortOrder(SortKey.ascending("$XDSFolderUniqueId")));
        context.getResp().setFolders(entries(Folder::new, "2.2", "2.1"));
        context.getResp().setDocumentEntries(entries(DocumentEntry::new, "1.2", "1.1"));

        ResultSorter.sort(context);

        assertEquals(List.of("2.1", "2.2"), uniqueIds(context.getResp().getFolders()));
        assertEquals(List.of("1.2", "1.1"), uniqueIds(context.getResp().getDocumentEntries()));
    }

    /**
     * Sorting an empty list is not honoring the order: a folder query ordered by a document attribute
     * orders nothing, and must not claim otherwise.
     */
    @Test
    void anOrderThatOrdersNothingIsNotHonored() {
        var context = context(new FindFoldersQuery(), new SortOrder(SortKey.descending("$XDSDocumentEntryUniqueId")));
        context.getResp().setFolders(entries(Folder::new, "2.2", "2.1"));

        ResultSorter.sort(context);

        assertEquals(List.of("2.2", "2.1"), uniqueIds(context.getResp().getFolders()));
        assertNull(context.getResp().getHonoredSortOrder());
    }

    @Test
    void withoutAnOrderNothingIsReordered() {
        var context = context(new FindDocumentsQuery(), null);
        context.getResp().setDocumentEntries(entries(DocumentEntry::new, "1.2", "1.1"));

        ResultSorter.sort(context);

        assertEquals(List.of("1.2", "1.1"), uniqueIds(context.getResp().getDocumentEntries()));
        assertNull(context.getResp().getHonoredSortOrder());
    }

    private static QueryContext context(StoredQuery query, SortOrder sortOrder) {
        query.setSortOrder(sortOrder);
        return new QueryContext(new QueryRegistry(query), new QueryResponse(SUCCESS), "anyone");
    }

    private static <T extends XDSMetaClass> List<T> entries(Supplier<T> factory, String... uniqueIds) {
        return new ArrayList<>(Stream.of(uniqueIds).map(uniqueId -> {
            var entry = factory.get();
            entry.setUniqueId(uniqueId);
            entry.setEntryUuid("urn:uuid:" + uniqueId);
            return entry;
        }).toList());
    }

    private static List<String> uniqueIds(List<? extends XDSMetaClass> entries) {
        return entries.stream().map(XDSMetaClass::getUniqueId).toList();
    }
}
