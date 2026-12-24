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
package org.openehealth.ipf.platform.camel.ihe.ws;

import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.jaxws.context.WrappedMessageContext;
import org.apache.cxf.jaxws.endpoint.dynamic.JaxWsDynamicClientFactory;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class HeaderUtilsTest {

    private static final String HEADERS_KEY = AbstractWsEndpoint.INCOMING_HTTP_HEADERS;

    private static final Map<?, ?> CUSTOM_HEADERS_1 = Map.of("custom-key-1", "custom-value-1");
    private static final Map<?, ?> CUSTOM_HEADERS_2 = Map.of("custom-key-2", "custom-value-2");

    private static final Map<?, ?> DEFAULT_HEADERS = Map.of("default-key", "default-value");

    private static final Supplier<Map<?, ?>> DEFAULT_HEADERS_SUPPLIER = () -> DEFAULT_HEADERS;

    private static Endpoint endpoint;

    @BeforeAll
    public static void beforeAll() throws Exception {
        endpoint = JaxWsDynamicClientFactory
            .newInstance()
            .createClient(new ClassPathResource("test-service.wsdl").getURL())
            .getEndpoint();
    }

    private static WrappedMessageContext createMessageContext(
        boolean oneWay,
        Map<?, ?> inputMessageHeaderValues,
        Message outputMessage,
        Map<?, ?> outputMessageHeaderValues)
    {
        var exchange = new ExchangeImpl();
        exchange.setOneWay(oneWay);
        exchange.put(Endpoint.class, endpoint);

        var inputMessage = new MessageImpl();
        if (inputMessageHeaderValues != null) {
            inputMessage.put(HEADERS_KEY, inputMessageHeaderValues);
        }
        exchange.setInMessage(inputMessage);

        if (outputMessage != null) {
            if (outputMessageHeaderValues != null) {
                outputMessage.put(HEADERS_KEY, outputMessageHeaderValues);
            }
            exchange.setOutMessage(outputMessage);
        }

        return new WrappedMessageContext(inputMessage);
    }

    /**
     * In-out exchange, useInput=true, output message shall not matter.
     */
    @Test
    void testInOutExchangeInputMessage() {
        assertEquals(DEFAULT_HEADERS, HeaderUtils.getHeaders(
            createMessageContext(false, null, new MessageImpl(), CUSTOM_HEADERS_2),
            HEADERS_KEY,
            true,
            true,
            DEFAULT_HEADERS_SUPPLIER));

        assertEquals(CUSTOM_HEADERS_1, HeaderUtils.getHeaders(
            createMessageContext(false, CUSTOM_HEADERS_1, new MessageImpl(), CUSTOM_HEADERS_2),
            HEADERS_KEY,
            true,
            true,
            DEFAULT_HEADERS_SUPPLIER));
    }

    /**
     * One-way exchange, useInput=false --> the result is always null,
     * even if the output message does exist from whatever reason.
     */
    @Test
    void testOneWayExchangeOutputMessage() {
        assertNull(HeaderUtils.getHeaders(
            createMessageContext(true, null, null, null),
            HEADERS_KEY,
            false,
            false,
            DEFAULT_HEADERS_SUPPLIER));

        assertNull(HeaderUtils.getHeaders(
            createMessageContext(true, null, null, null),
            HEADERS_KEY,
            false,
            true,
            DEFAULT_HEADERS_SUPPLIER));

        assertNull(HeaderUtils.getHeaders(
            createMessageContext(true, null, new MessageImpl(), CUSTOM_HEADERS_2),
            HEADERS_KEY,
            false,
            true,
            DEFAULT_HEADERS_SUPPLIER));
    }

    /**
     * In-out exchange, useInput=false, the output message and its headers are allowed to be created.
     */
    @Test
    void testInOutExchangeOutputMessageCanBeCreated() {
        assertEquals(CUSTOM_HEADERS_2, HeaderUtils.getHeaders(
            createMessageContext(false, null, new MessageImpl(), CUSTOM_HEADERS_2),
            HEADERS_KEY,
            false,
            true,
            DEFAULT_HEADERS_SUPPLIER));

        assertEquals(DEFAULT_HEADERS, HeaderUtils.getHeaders(
            createMessageContext(false, null, new MessageImpl(), null),
            HEADERS_KEY,
            false,
            true,
            DEFAULT_HEADERS_SUPPLIER));

        assertEquals(DEFAULT_HEADERS, HeaderUtils.getHeaders(
            createMessageContext(false, null, null, null),
            HEADERS_KEY,
            false,
            true,
            DEFAULT_HEADERS_SUPPLIER));
    }

    /**
     * In-out exchange, useInput=false, the output message and its headers are not allowed to be created.
     */
    @Test
    void testInOutExchangeOutputMessageCannotBeCreated() {
        assertNull(HeaderUtils.getHeaders(
            createMessageContext(false, null, new MessageImpl(), null),
            HEADERS_KEY,
            false,
            false,
            DEFAULT_HEADERS_SUPPLIER));

        assertNull(HeaderUtils.getHeaders(
            createMessageContext(false, null, null, null),
            HEADERS_KEY,
            false,
            false,
            DEFAULT_HEADERS_SUPPLIER));
    }

}
