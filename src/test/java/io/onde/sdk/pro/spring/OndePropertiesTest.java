/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 */
package io.onde.sdk.pro.spring;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Tests for {@link OndeProperties} kebab-case binding from Spring's environment (D47.4.2,
 * prompt 09.11.0a Phase 5). Skeletal — exercises representative property paths and the
 * default fall-through.
 */
class OndePropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(EnablePropsConfig.class);

    @Test
    void kebabCaseBindingProducesExpectedRecord() {
        runner.withPropertyValues(
                        "onde.signing.type=software",
                        "onde.signing.key-path=/var/onde/producer-key.pem",
                        "onde.store.mode=embedded",
                        "onde.store.embedded-data-dir=/var/onde/data",
                        "onde.consumer.reorder-buffer-ttl=PT5M",
                        "onde.runtime-mode=REFLECTION")
                .run(
                        ctx -> {
                            OndeProperties props = ctx.getBean(OndeProperties.class);
                            assertThat(props.signing().type()).isEqualTo("software");
                            assertThat(props.signing().keyPath())
                                    .isEqualTo(Path.of("/var/onde/producer-key.pem"));
                            assertThat(props.store().mode()).isEqualTo("embedded");
                            assertThat(props.store().embeddedDataDir())
                                    .isEqualTo(Path.of("/var/onde/data"));
                            assertThat(props.consumer().reorderBufferTtl())
                                    .isEqualTo(Duration.ofMinutes(5));
                            assertThat(props.runtimeMode())
                                    .isEqualTo(OndeProperties.RuntimeMode.REFLECTION);
                        });
    }

    @Test
    void defaultsAppliedWhenNothingConfigured() {
        runner.run(
                ctx -> {
                    OndeProperties props = ctx.getBean(OndeProperties.class);
                    // The compact constructor fills in all sub-records.
                    assertThat(props.signing()).isNotNull();
                    assertThat(props.store()).isNotNull();
                    assertThat(props.consumer()).isNotNull();
                    assertThat(props.runtimeMode())
                            .isEqualTo(OndeProperties.RuntimeMode.REFLECTION);
                    assertThat(props.signing().type()).isEqualTo("software");
                    assertThat(props.store().mode()).isEqualTo("embedded");
                });
    }

    @Test
    void runtimeModeAcceptsAnnotationProcessing() {
        runner.withPropertyValues("onde.runtime-mode=ANNOTATION_PROCESSING")
                .run(
                        ctx -> {
                            OndeProperties props = ctx.getBean(OndeProperties.class);
                            assertThat(props.runtimeMode())
                                    .isEqualTo(OndeProperties.RuntimeMode.ANNOTATION_PROCESSING);
                        });
    }

    @EnableConfigurationProperties(OndeProperties.class)
    static class EnablePropsConfig {}
}
