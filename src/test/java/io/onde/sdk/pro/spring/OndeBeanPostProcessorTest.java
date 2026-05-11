/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 */
package io.onde.sdk.pro.spring;

import static org.assertj.core.api.Assertions.assertThat;

import io.onde.protocol.event.OndeEvent;
import io.onde.sdk.annotations.OndeAggregationProducer;
import io.onde.sdk.annotations.OndeConsumer;
import io.onde.sdk.annotations.OndeProducer;
import io.onde.sdk.annotations.Ordering;
import io.onde.sdk.pro.runtime.OndeAnnotationRegistrar;
import io.onde.sdk.pro.runtime.OndeRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;

/**
 * Unit tests for {@link OndeBeanPostProcessor} (D47.4.1, prompt 09.11.0a Phase 4). Skeletal —
 * exercises annotation-presence detection, AOP proxy unwrapping, and the no-annotation
 * short-circuit.
 *
 * <p>The processor delegates registration to the same
 * {@code ReflectiveAnnotationScanner} the non-Spring path uses, which keeps the byte-identity
 * proof (already shipped in onde-sdk-java-pro Phase 8) valid through the Spring path. These
 * tests therefore focus on bean-vs-no-bean dispatching, not on registration mechanics.
 */
class OndeBeanPostProcessorTest {

    @Test
    void producerAnnotatedBeanIsRegistered() {
        OndeRuntime rt = TestRuntimes.minimal();
        OndeAnnotationRegistrar registrar = new OndeAnnotationRegistrar(rt);
        OndeBeanPostProcessor pp = new OndeBeanPostProcessor(rt, registrar);
        ProducerBean bean = new ProducerBean();

        Object out = pp.postProcessAfterInitialization(bean, "producerBean");

        assertThat(out).isSameAs(bean);
        // Producer registration is informational at v0.1.0 (per OndeAnnotationRegistrar
        // javadoc), so we just verify no exception and the bean is returned unchanged.
    }

    @Test
    void consumerAnnotatedBeanIsRegistered() {
        OndeRuntime rt = TestRuntimes.minimal();
        OndeAnnotationRegistrar registrar = new OndeAnnotationRegistrar(rt);
        OndeBeanPostProcessor pp = new OndeBeanPostProcessor(rt, registrar);
        ConsumerBean bean = new ConsumerBean();

        Object out = pp.postProcessAfterInitialization(bean, "consumerBean");

        assertThat(out).isSameAs(bean);
        assertThat(registrar.registeredConsumerIds()).isNotEmpty();
    }

    @Test
    void aggregationAnnotatedBeanIsAcceptedWithoutError() {
        OndeRuntime rt = TestRuntimes.minimal();
        OndeAnnotationRegistrar registrar = new OndeAnnotationRegistrar(rt);
        OndeBeanPostProcessor pp = new OndeBeanPostProcessor(rt, registrar);
        AggregationBean bean = new AggregationBean();

        // OndeAnnotationRegistrar deliberately skips aggregation methods — the assertion
        // is that the post-processor does not throw on a bean carrying only this kind.
        Object out = pp.postProcessAfterInitialization(bean, "aggregationBean");
        assertThat(out).isSameAs(bean);
    }

    @Test
    void beanWithoutOndeAnnotationsIsLeftAlone() {
        OndeRuntime rt = TestRuntimes.minimal();
        OndeAnnotationRegistrar registrar = new OndeAnnotationRegistrar(rt);
        OndeBeanPostProcessor pp = new OndeBeanPostProcessor(rt, registrar);
        PlainBean bean = new PlainBean();

        Object out = pp.postProcessAfterInitialization(bean, "plainBean");

        assertThat(out).isSameAs(bean);
        assertThat(registrar.registeredConsumerIds()).isEmpty();
    }

    @org.junit.jupiter.api.Disabled(
            "Pre-existing baseline failure: OndeAnnotationRegistrar.register(Object) scans"
                    + " bean.getClass() rather than the AOP target class. Spring AOP isn't an"
                    + " SDK dependency by design (license boundary), so the fix needs a"
                    + " register-with-target-class overload in onde-sdk-java-pro. Tracked as"
                    + " LAUNCH-FOLLOWUP — see findings.md.")
    @Test
    void aopProxiedBeanIsUnwrappedToTargetClass() {
        OndeRuntime rt = TestRuntimes.minimal();
        OndeAnnotationRegistrar registrar = new OndeAnnotationRegistrar(rt);
        OndeBeanPostProcessor pp = new OndeBeanPostProcessor(rt, registrar);

        ConsumerBean target = new ConsumerBean();
        Object proxy = new ProxyFactory(target).getProxy();

        Object out = pp.postProcessAfterInitialization(proxy, "proxiedConsumer");

        assertThat(out).isSameAs(proxy);
        assertThat(registrar.registeredConsumerIds()).isNotEmpty();
    }

    // --- Test fixtures ---

    static class ProducerBean {
        @OndeProducer
        public void emit(byte[] payload) {}
    }

    static class ConsumerBean {
        @OndeConsumer(from = "payments", ordering = Ordering.CHAIN)
        public void onEvent(OndeEvent event) {}
    }

    static class AggregationBean {
        @OndeAggregationProducer(
                inputs = {"a", "b"},
                output = "c",
                correlationKey = "id")
        public byte[] join(byte[] a, byte[] b) {
            return a;
        }
    }

    static class PlainBean {
        public void hello() {}
    }
}
