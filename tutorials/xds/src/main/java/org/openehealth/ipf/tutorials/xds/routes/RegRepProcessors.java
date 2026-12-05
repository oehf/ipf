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
package org.openehealth.ipf.tutorials.xds.routes;

import org.apache.camel.Exchange;
import org.apache.camel.Expression;
import org.apache.camel.Processor;
import org.apache.camel.support.ExpressionAdapter;
import org.openehealth.ipf.commons.ihe.xds.core.validate.ValidationMessage;
import org.openehealth.ipf.commons.ihe.xds.core.validate.XDSMetaDataException;
import org.openehealth.ipf.tutorials.xds.model.QueryContext;
import org.openehealth.ipf.tutorials.xds.model.SubmissionContext;

import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Adapts the steps of the registry and repository to Camel, as processors and expressions to use with
 * {@code .process(...)} and {@code .split(...)}.
 * <p>
 * The steps themselves -- searches, submission steps, sorting, paging -- are plain functions on a
 * {@link QueryContext} or {@link SubmissionContext}, and can be tested without Camel. This is the only
 * place where they meet the exchange: the context is the message body, and a step runs on it.
 *
 * @author Jens Riemschneider
 * @author Christian Ohr
 * @since 6.2
 */
public final class RegRepProcessors {

    private RegRepProcessors() {
    }

    /** Runs a step on the {@link QueryContext} in the message body. */
    public static Processor withQuery(Consumer<? super QueryContext> step) {
        return onBody(QueryContext.class, step);
    }

    /** Runs a step on the {@link SubmissionContext} in the message body. */
    public static Processor withSubmission(Consumer<? super SubmissionContext> step) {
        return onBody(SubmissionContext.class, step);
    }

    /**
     * Splits a submission into one {@link SubmissionContext} per entry.
     *
     * @param entries the entries to split into
     * @return an expression for {@code .split(...)}
     */
    public static Expression entries(Function<? super SubmissionContext, ? extends Collection<?>> entries) {
        return new ExpressionAdapter() {
            @Override
            public Object evaluate(Exchange exchange) {
                var context = exchange.getIn().getBody(SubmissionContext.class);
                return entries.apply(context).stream().map(context::withEntry).toList();
            }
        };
    }

    /** Fails the transaction with the given error. */
    public static Processor fail(ValidationMessage message) {
        return exchange -> {
            throw new XDSMetaDataException(message);
        };
    }

    private static <C> Processor onBody(Class<C> type, Consumer<? super C> step) {
        return exchange -> step.accept(exchange.getIn().getMandatoryBody(type));
    }
}
