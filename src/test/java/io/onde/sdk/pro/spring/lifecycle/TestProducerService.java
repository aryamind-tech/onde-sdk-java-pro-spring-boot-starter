/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 */
package io.onde.sdk.pro.spring.lifecycle;

import io.onde.protocol.event.OndeEvent;
import io.onde.sdk.annotations.OndeConsumer;
import io.onde.sdk.annotations.OndeProducer;
import io.onde.sdk.annotations.Ordering;
import org.springframework.stereotype.Component;

/**
 * Component-scanned Spring bean exposing both a {@link OndeProducer @OndeProducer}- and a
 * {@link OndeConsumer @OndeConsumer}-annotated method so the bean post-processor handles
 * both registration paths in one fixture (F-14 closure, prompt 09.07.1).
 *
 * <p>The producer surface in {@code onde-sdk-java-core} is a marker at v0.1.0 (no
 * {@code log} element exists yet, per its javadoc), so {@link #processEvent(String)}
 * simulates "first invocation" through a plain method call. Real producer emission goes
 * through {@code OndeRuntime.invokeProducer(...)} directly; the registrar's role is
 * annotation discovery, not dynamic-proxy interception.
 *
 * <p>The consumer method is required so {@code OndeAnnotationRegistrar.registeredConsumerIds()}
 * is non-empty after the post-processor runs — used as the smoke-test in the integration
 * test's {@code contextBootsAndAutoRegistersConsumer} case.
 */
@Component
public class TestProducerService {

    @OndeProducer
    public String processEvent(String payload) {
        return "processed:" + payload;
    }

    @OndeConsumer(from = "test-events", ordering = Ordering.CHAIN)
    public void onTestEvent(OndeEvent event) {
        // Application logic — kept empty; the lifecycle integration tests assert on the
        // emission seam, not on the consumer's behaviour.
    }
}
