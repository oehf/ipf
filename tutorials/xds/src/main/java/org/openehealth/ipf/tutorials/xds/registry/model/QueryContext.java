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
package org.openehealth.ipf.tutorials.xds.registry.model;

import lombok.Getter;
import lombok.ToString;
import org.openehealth.ipf.commons.ihe.xds.core.requests.QueryRegistry;
import org.openehealth.ipf.commons.ihe.xds.core.requests.query.Query;
import org.openehealth.ipf.commons.ihe.xds.core.responses.QueryResponse;

import java.util.Objects;

/**
 * A query context holds a stored query while the registry answers it: the request, the response under
 * construction, and who the query arrived on behalf of.
 *
 * @author Christian Ohr
 * @since 6.2
 */
@Getter
@ToString(of = {"req", "resp", "requestor"})
public class QueryContext {

    private final QueryRegistry req;
    private final QueryResponse resp;
    /**
     * Whoever the query arrived on behalf of, which is what the results are authorized against. Taken
     * from the transaction when the query arrives, so that nothing downstream has to know where it came
     * from.
     */
    private final String requestor;

    public QueryContext(QueryRegistry req, QueryResponse resp, String requestor) {
        this.req = Objects.requireNonNull(req, "req");
        this.resp = Objects.requireNonNull(resp, "resp");
        this.requestor = Objects.requireNonNull(requestor, "requestor");
    }

    /**
     * @return the stored query of the request
     */
    public Query query() {
        return req.getQuery();
    }
}
