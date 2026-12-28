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

import org.openehealth.ipf.commons.ihe.xds.core.requests.query.StoredQuery;
import org.openehealth.ipf.tutorials.xds.registry.model.QueryContext;

import java.util.Comparator;
import java.util.List;

import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.SortOrderComparators.documentEntryComparator;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.SortOrderComparators.folderComparator;
import static org.openehealth.ipf.commons.ihe.xds.core.requests.query.SortOrderComparators.submissionSetComparator;

/**
 * The result sorter serves the ordering half of the ordering and paging extension of ITI-18. The requested
 * order arrives in the {@code $XDSSortOrder} slot of the stored query.
 * <p>
 * ITI-18 does not define it, so a registry is free to ignore it. That is precisely why this sorter reports
 * back what it did. Without {@code honoredSortOrder} a consumer cannot tell an applied order from an
 * ignored one, and would have to assume the worst and sort again itself.
 * <p>
 * Document entries, folders and submission sets are each ordered by their own comparator, because the
 * attribute names differ by object type. The same concept is {@code $XDSDocumentEntryUniqueId} for a
 * document entry and {@code $XDSFolderUniqueId} for a folder. Associations carry no orderable metadata
 * and are left alone.
 *
 * @author Christian Ohr
 * @see ResultPager
 * @since 6.2
 */
public final class ResultSorter {

    private ResultSorter() {
    }

    /**
     * Orders the results of the response in place, as the stored query of the request asks for, and
     * reports the order back as honored if it ordered anything.
     * <p>
     * Ordering has to come before paging, because a window into an undefined order can repeat and skip
     * entries.
     */
    public static void sort(QueryContext context) {
        var response = context.getResp();
        var sortOrder = context.query() instanceof StoredQuery storedQuery
                ? storedQuery.getSortOrder()
                : null;

        // An order naming document entry attributes yields no folder comparator and vice versa, so in
        // practice only the kind the consumer asked about is reordered. Sorting an empty list does not count
        // as honoring the order: a folder query ordered by a document attribute would otherwise sort no
        // documents, report success, and leave the consumer believing its folders came back ordered.
        var ordered = sortInPlace(response.getDocumentEntries(), documentEntryComparator(sortOrder));
        ordered |= sortInPlace(response.getFolders(), folderComparator(sortOrder));
        ordered |= sortInPlace(response.getSubmissionSets(), submissionSetComparator(sortOrder));
        if (ordered) {
            response.setHonoredSortOrder(sortOrder);
        }
    }

    /**
     * @param results    the results to order, in place
     * @param comparator the order to apply, or null if the requested one names none of this kind's
     *                   attributes
     * @return whether results were actually ordered, which is what the registry reports back as honored
     */
    private static <T> boolean sortInPlace(List<T> results, Comparator<? super T> comparator) {
        if (comparator == null || results.isEmpty()) {
            return false;
        }
        results.sort(comparator);
        return true;
    }
}
