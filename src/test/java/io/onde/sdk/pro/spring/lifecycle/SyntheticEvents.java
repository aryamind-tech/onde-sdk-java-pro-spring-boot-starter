/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 */
package io.onde.sdk.pro.spring.lifecycle;

import io.onde.protocol.event.EventHash;
import io.onde.protocol.event.OndeEvent;
import java.util.List;

/**
 * Test-only factory that builds minimal {@link OndeEvent} instances suitable for driving the
 * {@link io.onde.sdk.pro.consumer.ConsumerDispatcher} during the F-14 closure integration
 * tests (prompt 09.07.1). The dispatcher does not validate the schema-hash, fingerprint, or
 * signature on inbound events — that is the verifier's job — so synthetic byte fillers suffice
 * for exercising the error-reporter / metrics seam.
 */
final class SyntheticEvents {

    private SyntheticEvents() {}

    /**
     * Build a single-party {@link OndeEvent} with the supplied {@code payload} and zero-filled
     * crypto fields. Hash and parent hash are {@link EventHash#GENESIS} so the event is
     * self-consistent for the dispatcher's purposes.
     */
    static OndeEvent buildPayloadOnly(byte[] payload) {
        byte[] zeroes32 = new byte[EventHash.LENGTH];
        return new OndeEvent(
                EventHash.GENESIS,
                EventHash.GENESIS,
                /* hlc */ 0L,
                /* schemaHash */ zeroes32,
                /* producerKeyFingerprint */ zeroes32,
                payload,
                /* producerSignature */ new byte[0],
                /* intendedAfter */ List.of());
    }
}
