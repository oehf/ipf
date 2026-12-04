/*
 * Copyright 2018 the original author or authors.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.openehealth.ipf.commons.audit.queue;

import org.openehealth.ipf.commons.audit.AuditContext;
import org.openehealth.ipf.commons.audit.AuditException;
import org.openehealth.ipf.commons.audit.marshal.dicom.Current;
import org.openehealth.ipf.commons.audit.model.AuditMessage;
import org.openehealth.ipf.commons.audit.unmarshal.dicom.DICOMAuditParser;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * For testing only: an implementation that records the audit messages in memory.
 * After some time, this will cause OutOfMemoryErrors.
 * <p>
 * By default, each recorded message is checked against the model rules ({@link AuditMessage#validate()}) and, serialized
 * as DICOM, against the DICOM audit message schema. As the audit strategies swallow audit failures, violations are
 * reported when the recorded messages are read.
 *
 * @author Christian Ohr
 * @since 3.5
 */
public class RecordingAuditMessageQueue implements AbstractMockedAuditMessageQueue {

    private static final DICOMAuditParser PARSER = new DICOMAuditParser();

    private final List<AuditMessage> messages = new CopyOnWriteArrayList<>();
    private final List<RuntimeException> violations = new CopyOnWriteArrayList<>();
    private final boolean validating;

    public RecordingAuditMessageQueue() {
        this(true);
    }

    /**
     * @param validating if true, each recorded message is checked against the model rules and the DICOM schema
     */
    public RecordingAuditMessageQueue(boolean validating) {
        this.validating = validating;
    }

    @Override
    public void audit(AuditContext auditContext, AuditMessage... auditMessages) {
        for (var auditMessage : auditMessages) {
            if (validating) {
                validate(auditMessage);
            }
            messages.add(auditMessage);
        }
    }

    private void validate(AuditMessage auditMessage) {
        try {
            auditMessage.validate();
            PARSER.parse(Current.INSTANCE.marshal(auditMessage, false), true);
        } catch (RuntimeException e) {
            violations.add(e);
        }
    }

    /**
     * @return the recorded messages
     * @throws AuditException if a recorded message violates the model rules or the DICOM schema
     */
    @Override
    public List<AuditMessage> getMessages() {
        if (!violations.isEmpty()) {
            var e = new AuditException("Recorded invalid audit message(s): " + violations.get(0).getMessage(), violations.get(0));
            violations.stream()
                    .skip(1)
                    .forEach(e::addSuppressed);
            throw e;
        }
        return Collections.unmodifiableList(messages);
    }

    public Optional<AuditMessage> getFirstMessage() {
        return getMessages().stream().findFirst();
    }

    /**
     * Clears the message list and the recorded violations
     */
    @Override
    public void clear() {
        messages.clear();
        violations.clear();
    }

}
