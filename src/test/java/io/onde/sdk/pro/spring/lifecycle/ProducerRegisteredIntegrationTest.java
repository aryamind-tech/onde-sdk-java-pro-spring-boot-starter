/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 */
package io.onde.sdk.pro.spring.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import io.onde.protocol.event.OndeEvent;
import io.onde.protocol.lifecycle.LifecycleSchemaHashes;
import io.onde.sdk.pro.runtime.EventSink;
import io.onde.sdk.pro.runtime.OndeAnnotationRegistrar;
import io.onde.sdk.pro.runtime.OndeRuntime;
import io.onde.sdk.pro.spring.OndeBeanPostProcessor;
import io.onde.sdk.pro.spring.TestRuntimes;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

/**
 * Integration tests for {@code producer.registered} and {@code producer.suspended} lifecycle
 * event emission through the Spring Boot starter (D47 / D47.2; F-14 closure, prompt 09.07.1).
 *
 * <h2>F-16 (NEW finding surfaced during 09.07.1 reconnaissance)</h2>
 *
 * <p>The 09.07 alignment audit (F-14) recorded the {@code producer.registered} hook as
 * "wired" but the F-14-closure reconnaissance pass (prompt 09.07.1 Phase 0) found that
 * <b>no production code path emits a {@code producer.registered} event end-to-end</b>:
 *
 * <ul>
 *   <li>{@code RuntimeLifecycleCodec.encodeRegistered(...)} exists with full unit-test coverage
 *       in {@code onde-protocol}.
 *   <li>{@code OndeAnnotationRegistrar.register(Object)} discovers
 *       {@code @OndeProducer}-annotated methods via {@code ReflectiveAnnotationScanner} and
 *       counts them, but does not call any lifecycle emitter.
 *   <li>{@code OndeBeanPostProcessor.postProcessAfterInitialization(...)} delegates to the same
 *       registrar and likewise emits nothing.
 *   <li>No graceful-shutdown hook on {@code OndeRuntime} (no {@code shutdown()} method, no
 *       {@code @PreDestroy}, no Spring lifecycle), so the prompt's draft
 *       {@code producerSuspendedEmittedOnGracefulShutdown} test cannot run end-to-end —
 *       {@code LifecycleApiImpl.suspend(...)} exists but must be invoked manually by
 *       application code, it is not auto-fired on bean teardown.
 * </ul>
 *
 * <p>Per the F-14 closure prompt's "If a bug surfaces, surface it as an inline finding before
 * fixing" rule, the integration tests below are {@link Disabled} pending a follow-up that
 * wires the emitters. They document the intended end-to-end contract so a future PR has an
 * executable acceptance test the moment it lands the wiring. F-16 is filed against
 * {@code findings.md} as part of this prompt's Phase 4.
 *
 * <h2>Test bootstrap</h2>
 *
 * <p>This test deliberately does NOT use the full {@code OndeAutoConfiguration} — that
 * autoconfig requires {@code onde.store.embedded-data-dir} + a real EC key on disk, which
 * collide with the integration-test goal of exercising the lifecycle emission seam in
 * isolation. Instead the test wires the {@link OndeBeanPostProcessor} directly with a
 * test-supplied {@link OndeRuntime} backed by {@link TestRuntimes#minimalWithSink}, so the
 * {@link LifecycleEventCapture} sink receives every event the runtime would publish.
 */
@SpringBootTest(classes = ProducerRegisteredIntegrationTest.TestProducerApp.class)
class ProducerRegisteredIntegrationTest {

    @Autowired private OndeRuntime runtime;
    @Autowired private OndeAnnotationRegistrar registrar;
    @Autowired private LifecycleEventCapture capture;
    @Autowired private TestProducerService producerService;

    @BeforeEach
    void resetCapture() {
        capture.clear();
    }

    @Test
    void contextBootsAndAutoRegistersConsumer() {
        // Sanity: the @OndeConsumer-annotated method (in TestConsumerService) is auto-registered
        // through the BeanPostProcessor → registrar chain. @OndeProducer methods are
        // informational at v0.1.0 (per OndeAnnotationRegistrar javadoc) so we do not assert
        // on registered producer ids — only on consumers.
        assertThat(runtime).isNotNull();
        assertThat(registrar.registeredConsumerIds())
                .as("@OndeConsumer-annotated methods are auto-registered through the post-processor")
                .isNotEmpty();
    }

    @Test
    @Disabled(
            "F-16: producer.registered emission is not wired in v0.1.0 — "
                    + "OndeAnnotationRegistrar.register() never calls "
                    + "RuntimeLifecycleCodec.encodeRegistered(). Codec + unit tests exist; "
                    + "end-to-end emission deferred to follow-up. See class javadoc.")
    void producerRegisteredEmittedOnFirstInvocation() {
        // Trigger first invocation of @OndeProducer-annotated method.
        producerService.processEvent("test-001");

        byte[] producerRegisteredSchemaHash = LifecycleSchemaHashes.PRODUCER_REGISTERED;
        List<OndeEvent> registrationEvents =
                capture.eventsBySchemaHash(producerRegisteredSchemaHash);

        assertThat(registrationEvents)
                .as("producer.registered should emit exactly once on first invocation")
                .hasSize(1);
    }

    @Test
    @Disabled(
            "F-16: producer.registered emission is not wired in v0.1.0. "
                    + "Once the registrar emits, this test verifies idempotency: subsequent "
                    + "invocations must NOT emit additional registration events. See class "
                    + "javadoc.")
    void producerRegisteredEmittedOnceAcrossMultipleInvocations() {
        for (int i = 0; i < 5; i++) {
            producerService.processEvent("test-" + i);
        }
        byte[] schemaHash = LifecycleSchemaHashes.PRODUCER_REGISTERED;
        assertThat(capture.eventsBySchemaHash(schemaHash))
                .as("producer.registered should emit only on first invocation")
                .hasSize(1);
    }

    @Test
    @Disabled(
            "F-16: graceful-shutdown emission is not wired in v0.1.0 — "
                    + "OndeRuntime exposes no shutdown() method, no @PreDestroy, no Spring "
                    + "lifecycle hook. LifecycleApiImpl.suspend() exists but must be invoked "
                    + "manually by application code. Additionally, the legacy "
                    + "ProducerSuspended event is wrapped in the LifecycleEvent oneof envelope "
                    + "and not exposed via LifecycleSchemaHashes — discrimination would have "
                    + "to use the envelope's schema-hash plus payload-side oneof inspection. "
                    + "See class javadoc.")
    void producerSuspendedEmittedOnGracefulShutdown() {
        producerService.processEvent("init");
        // No-op: runtime.shutdown() does not exist.
        // Once wired, this assertion would inspect events for a ProducerSuspended payload
        // (either via a future LifecycleSchemaHashes.PRODUCER_SUSPENDED constant or via
        // LifecycleEvent.parseFrom(...).hasSuspended()).
        assertThat(capture.events())
                .as("producer.suspended should emit on graceful shutdown")
                .isNotEmpty();
    }

    /**
     * Minimal Spring Boot application that wires the {@link OndeBeanPostProcessor} directly
     * (bypassing {@link io.onde.sdk.pro.spring.OndeAutoConfiguration}) so the integration test
     * does not need an on-disk EC key or a configured embedded data directory. The bean
     * post-processor is the wiring under test; replacing the auto-config with explicit beans
     * keeps the test focused on the lifecycle-emission seam.
     */
    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = io.onde.sdk.pro.spring.OndeAutoConfiguration.class)
    @ComponentScan(
            basePackageClasses = TestProducerApp.class,
            // Restrict the scan to TestProducerService only — without the explicit filter,
            // the lifecycle package's other inner-class @SpringBootConfiguration test apps
            // (ConsumerErrorIntegrationTest.TestConsumerApp) get picked up and clash with
            // this test's bean definitions when the surefire fork runs both classes in
            // sequence.
            useDefaultFilters = false,
            includeFilters =
                    @org.springframework.context.annotation.ComponentScan.Filter(
                            type = org.springframework.context.annotation.FilterType.ASSIGNABLE_TYPE,
                            classes = TestProducerService.class))
    public static class TestProducerApp {

        @Bean
        public LifecycleEventCapture lifecycleEventCapture() {
            return new LifecycleEventCapture();
        }

        @Bean
        public EventSink testEventSink(LifecycleEventCapture capture) {
            return capture::capture;
        }

        @Bean
        public OndeRuntime ondeRuntime(EventSink sink) {
            return TestRuntimes.minimalWithSink(sink);
        }

        @Bean
        public OndeAnnotationRegistrar ondeAnnotationRegistrar(OndeRuntime runtime) {
            return new OndeAnnotationRegistrar(runtime);
        }

        @Bean
        public OndeBeanPostProcessor ondeBeanPostProcessor(
                OndeRuntime runtime, OndeAnnotationRegistrar registrar) {
            return new OndeBeanPostProcessor(runtime, registrar);
        }
    }
}
