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
import io.onde.sdk.annotations.OndeConsumer;
import io.onde.sdk.annotations.Ordering;
import io.onde.sdk.pro.consumer.ConsumerDispatcher;
import io.onde.sdk.pro.runtime.EventSink;
import io.onde.sdk.pro.runtime.OndeAnnotationRegistrar;
import io.onde.sdk.pro.runtime.OndeRuntime;
import io.onde.sdk.pro.spring.OndeBeanPostProcessor;
import io.onde.sdk.pro.spring.TestRuntimes;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.stereotype.Component;

/**
 * Integration tests for {@code consumer.error} lifecycle event emission through the Spring
 * Boot starter (D47.2; F-14 closure, prompt 09.07.1).
 *
 * <h2>F-16 (NEW finding — see {@link ProducerRegisteredIntegrationTest} for full context)</h2>
 *
 * <p>Reconnaissance for F-14 closure surfaced that the registrar's wired error reporter
 * <b>only records metrics</b> ({@code runtime.metrics().recordConsumerError(consumerId)})
 * and does NOT emit a {@code consumer.error} lifecycle event:
 *
 * <pre>{@code
 * // OndeAnnotationRegistrar.java line 158-162
 * // Wire error reporter to record metrics on exception. Phase 7 will additionally emit a
 * // consumer.error lifecycle event from this same callback.
 * dispatcher = dispatcher.withErrorReporter(
 *         (event, t) -> runtime.metrics().recordConsumerError(am.consumerId()));
 * }</pre>
 *
 * <p>The "Phase 7 will additionally emit" comment in the registrar was never realised —
 * neither in 09.11 (the prompt that introduced the wiring) nor in any subsequent prompt.
 * Spec §6.2 (line 1041-1043) nevertheless promises emission ("an error reporter that emits
 * {@code consumer.error} lifecycle events when the developer's method throws (Phase 7 of
 * 09.11)"). Phase 5 of this prompt surfaces the spec inaccuracy.
 *
 * <p>The {@code consumerErrorEmittedWhenHandlerThrows} and {@code consumerHaltsAfterError}
 * tests below are {@link Disabled} pending the wiring follow-up. A passing
 * {@code metricsRecordConsumerErrorWhenHandlerThrows} smoke test verifies that the metric
 * counter at least gets incremented — the only behaviour that is genuinely wired today.
 */
@SpringBootTest(classes = ConsumerErrorIntegrationTest.TestConsumerApp.class)
class ConsumerErrorIntegrationTest {

    @Autowired private OndeRuntime runtime;
    @Autowired private OndeAnnotationRegistrar registrar;
    @Autowired private LifecycleEventCapture capture;
    @Autowired private FailingConsumerService consumer;
    @Autowired private TestEventEmitter emitter;

    @BeforeEach
    void resetState() {
        capture.clear();
        consumer.reset();
    }

    @Test
    void contextBootsAndRegistersFailingConsumer() {
        assertThat(runtime).isNotNull();
        assertThat(registrar.registeredConsumerIds())
                .as("FailingConsumerService.process is auto-registered through the post-processor")
                .contains("FailingConsumerService.process");
    }

    @Test
    void metricsRecordConsumerErrorWhenHandlerThrows() {
        // PASSING test — exercises the only end-to-end behaviour that v0.1.0 actually wires:
        // the error reporter increments the OndeMetrics counter when the handler throws.
        // This is the regression-guard for the metric path while F-16 (lifecycle-event
        // emission) remains pending.
        long errorsBefore =
                runtime.metrics().snapshotConsumer("FailingConsumerService.process").errors();

        try {
            emitter.emit("trigger-failure");
        } catch (RuntimeException expected) {
            // ConsumerDispatcher.deliverGuarded re-throws the handler exception after
            // invoking the error reporter — by design (D47.2). The reporter's side effect
            // (metric increment) is what the test asserts on.
        }

        long errorsAfter =
                runtime.metrics().snapshotConsumer("FailingConsumerService.process").errors();
        assertThat(errorsAfter - errorsBefore)
                .as("OndeMetrics.recordConsumerError should fire exactly once on a single throw")
                .isEqualTo(1L);
        assertThat(consumer.invocationCount())
                .as("the consumer's body must execute (and throw) before the error reporter fires")
                .isEqualTo(1);
    }

    @Test
    @Disabled(
            "F-16: consumer.error lifecycle event is NOT emitted in v0.1.0 — the wired "
                    + "error reporter only records a metric (runtime.metrics()."
                    + "recordConsumerError(...)). Codec exists in onde-protocol with full "
                    + "unit tests; the registrar's TODO comment ('Phase 7 will additionally "
                    + "emit a consumer.error lifecycle event') was never realised. See "
                    + "class javadoc.")
    void consumerErrorEmittedWhenHandlerThrows() {
        try {
            emitter.emit("trigger-failure");
        } catch (RuntimeException expected) {
            // see metricsRecordConsumerErrorWhenHandlerThrows for the rethrow rationale
        }

        byte[] errorSchemaHash = LifecycleSchemaHashes.CONSUMER_ERROR;
        List<OndeEvent> errorEvents = capture.eventsBySchemaHash(errorSchemaHash);

        assertThat(errorEvents)
                .as("consumer.error should emit exactly once on a single throw")
                .hasSize(1);
    }

    @Test
    @Disabled(
            "F-16: halt-after-error semantics (D47.2) are not enforced by ConsumerDispatcher "
                    + "in v0.1.0 — after the error reporter fires the dispatcher continues "
                    + "to accept subsequent onEvent(...) calls and re-invokes the handler. "
                    + "A halt-and-emit guard belongs alongside the consumer.error emission "
                    + "wiring; both ship together in the F-16 follow-up. See class javadoc.")
    void consumerHaltsAfterError() {
        try {
            emitter.emit("trigger-failure");
        } catch (RuntimeException expected) {
            /* see above */
        }
        assertThat(consumer.invocationCount()).isEqualTo(1);

        // Second event: consumer should be halted, not invoked. With the current wiring
        // it WILL be invoked, so this assertion fails — hence @Disabled.
        emitter.emit("after-failure");
        assertThat(consumer.invocationCount())
                .as("consumer should halt after first error per D47.2")
                .isEqualTo(1);
    }

    /**
     * Test app — same shape as {@link ProducerRegisteredIntegrationTest.TestProducerApp};
     * see that class's javadoc for why the autoconfig is excluded.
     */
    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = io.onde.sdk.pro.spring.OndeAutoConfiguration.class)
    @ComponentScan(
            basePackageClasses = TestConsumerApp.class,
            // Exclude the producer-side test bean — its @OndeConsumer would also register
            // and pollute the registeredConsumerIds() assertion.
            useDefaultFilters = false,
            includeFilters =
                    @org.springframework.context.annotation.ComponentScan.Filter(
                            type = org.springframework.context.annotation.FilterType.ASSIGNABLE_TYPE,
                            classes = FailingConsumerService.class))
    public static class TestConsumerApp {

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

        @Bean
        public TestEventEmitter testEventEmitter(OndeAnnotationRegistrar registrar) {
            return new TestEventEmitter(registrar);
        }
    }

    /**
     * Component-scanned consumer that throws on demand so the integration test can drive
     * the error path. The {@code from} value is informational at v0.1.0 — the test invokes
     * the dispatcher directly via {@link TestEventEmitter} rather than through a real source
     * log subscription.
     */
    @Component
    public static class FailingConsumerService {

        private final AtomicInteger invocationCount = new AtomicInteger();

        @OndeConsumer(from = "test-events", ordering = Ordering.CHAIN)
        public void process(OndeEvent event) {
            invocationCount.incrementAndGet();
            // Use the schema-hash bytes as the trigger discriminator — a real consumer would
            // decode the payload protobuf, but the v0.1.0 surface gives the test enough
            // signal via the event's payload bytes.
            String marker = new String(event.payload());
            if (marker.contains("trigger-failure")) {
                throw new RuntimeException("Simulated consumer failure for: " + marker);
            }
        }

        public int invocationCount() {
            return invocationCount.get();
        }

        public void reset() {
            invocationCount.set(0);
        }
    }

    /**
     * Test helper that synthesises a delivery to the registered {@link ConsumerDispatcher}
     * without a real source-log subscription. Mirrors the role the production framework's
     * source-iterator plays in dispatching events to {@code dispatcher.onEvent(...)}.
     */
    public static class TestEventEmitter {

        private final OndeAnnotationRegistrar registrar;

        public TestEventEmitter(OndeAnnotationRegistrar registrar) {
            this.registrar = registrar;
        }

        public void emit(String marker) {
            ConsumerDispatcher dispatcher = registrar.dispatcherFor("FailingConsumerService.process");
            if (dispatcher == null) {
                throw new IllegalStateException(
                        "no dispatcher for FailingConsumerService.process — registrar wiring failed");
            }
            // Build a minimal OndeEvent. The lifecycle integration tests only need the
            // payload bytes for the consumer's switch and (for the future emission test)
            // the event hash for the consumer.error reference. Schema-hash + signature can be
            // synthetic — the dispatcher does not validate them.
            OndeEvent event = SyntheticEvents.buildPayloadOnly(marker.getBytes());
            dispatcher.onEvent(event);
        }
    }
}
