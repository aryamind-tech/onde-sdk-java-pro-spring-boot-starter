/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Onde commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE.md). Commercial license terms apply.
 *
 * Unauthorized copying, distribution, modification, or use of this
 * file, via any medium, is strictly prohibited.
 */
package io.onde.sdk.pro.spring;

import io.onde.protocol.crypto.KeyFingerprint;
import io.onde.protocol.event.OndeEvent;
import io.onde.sdk.EventSigner;
import io.onde.sdk.persistence.ChainHeadStore;
import io.onde.sdk.persistence.ConsumerCheckpointer;
import io.onde.sdk.pro.persistence.internal.EmbeddedChainHeadStore;
import io.onde.sdk.pro.persistence.internal.EmbeddedConsumerCheckpointer;
import io.onde.sdk.pro.runtime.EventSink;
import io.onde.sdk.pro.runtime.OndeAnnotationRegistrar;
import io.onde.sdk.pro.runtime.OndeRuntime;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot auto-configuration for the Onde annotation runtime (D47.4.1, prompt 09.11.0a).
 *
 * <p>Wires {@link OndeRuntime}, {@link OndeAnnotationRegistrar}, the
 * {@link OndeBeanPostProcessor} that auto-discovers annotated beans, and (only when actuator
 * types are on the classpath) the {@link OndeMetricsActuatorEndpoint}. Every bean is
 * {@link ConditionalOnMissingBean} so applications can override any of them.
 *
 * <h2>Loading</h2>
 *
 * <p>Spring Boot 3.x discovers this class via the
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * file. The legacy {@code spring.factories} path is intentionally not used — Spring Boot 3.x
 * deprecated it.
 */
@AutoConfiguration
@ConditionalOnClass({SpringApplication.class, OndeRuntime.class})
@EnableConfigurationProperties(OndeProperties.class)
public class OndeAutoConfiguration {

    /**
     * Build the central {@link OndeRuntime} bean. Customers who want to wire a custom
     * {@link EventSink}, {@link ChainHeadStore}, etc. can either define their own
     * {@code OndeRuntime} bean (overriding this entirely) or define the individual collaborator
     * beans below.
     */
    @Bean
    @ConditionalOnMissingBean
    public OndeRuntime ondeRuntime(
            OndeProperties props,
            ChainHeadStore chainHeadStore,
            ConsumerCheckpointer consumerCheckpointer,
            EventSigner signer,
            EventSink sink,
            ProducerKeyMaterial keyMaterial) {
        return OndeRuntime.builder()
                .chainHeadStore(chainHeadStore)
                .consumerCheckpointer(consumerCheckpointer)
                .signer(signer)
                .producerKeyFingerprint(keyMaterial.fingerprint())
                .sink(sink)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public OndeAnnotationRegistrar ondeAnnotationRegistrar(OndeRuntime runtime) {
        return new OndeAnnotationRegistrar(runtime);
    }

    @Bean
    @ConditionalOnMissingBean
    public OndeBeanPostProcessor ondeBeanPostProcessor(
            OndeRuntime runtime, OndeAnnotationRegistrar registrar) {
        return new OndeBeanPostProcessor(runtime, registrar);
    }

    // --- Default collaborators (each is @ConditionalOnMissingBean so users can override) ---

    @Bean
    @ConditionalOnMissingBean
    public ChainHeadStore ondeChainHeadStore(OndeProperties props) {
        return buildChainHeadStore(props);
    }

    @Bean
    @ConditionalOnMissingBean
    public ConsumerCheckpointer ondeConsumerCheckpointer(OndeProperties props) {
        return buildConsumerCheckpointer(props);
    }

    @Bean
    @ConditionalOnMissingBean
    public ProducerKeyMaterial ondeProducerKeyMaterial(OndeProperties props) {
        return loadKeyMaterial(props);
    }

    @Bean
    @ConditionalOnMissingBean
    public EventSigner ondeEventSigner(ProducerKeyMaterial keyMaterial) {
        return new EventSigner(keyMaterial.privateKey());
    }

    /**
     * Default {@link EventSink} is a no-op — events advance the chain head but nothing is
     * persisted downstream. Applications wire their own sink (e.g. an Onde Store gRPC client)
     * by defining an {@code EventSink} bean.
     */
    @Bean
    @ConditionalOnMissingBean
    public EventSink ondeEventSink() {
        return new NoOpEventSink();
    }

    @Bean
    @ConditionalOnClass(name = "org.springframework.boot.actuate.endpoint.annotation.Endpoint")
    @ConditionalOnMissingBean
    public OndeMetricsActuatorEndpoint ondeMetricsEndpoint(
            OndeRuntime runtime, OndeAnnotationRegistrar registrar) {
        return new OndeMetricsActuatorEndpoint(runtime, registrar);
    }

    // --- Helpers (package-private for test introspection) ---

    static ChainHeadStore buildChainHeadStore(OndeProperties props) {
        String mode = props.store().mode();
        return switch (mode) {
            case "embedded" -> {
                Path dir = props.store().embeddedDataDir();
                if (dir == null) {
                    throw new IllegalStateException(
                            "onde.store.mode=embedded requires onde.store.embedded-data-dir");
                }
                yield new EmbeddedChainHeadStore(dir.resolve("head"));
            }
            case "store" -> throw new IllegalStateException(
                    "onde.store.mode=store ships in v0.1.1 — wire a custom ChainHeadStore @Bean"
                            + " for v0.1.0");
            default -> throw new IllegalStateException(
                    "unknown onde.store.mode: " + mode + " (expected: embedded | store)");
        };
    }

    static ConsumerCheckpointer buildConsumerCheckpointer(OndeProperties props) {
        String mode = props.store().mode();
        return switch (mode) {
            case "embedded" -> {
                Path dir = props.store().embeddedDataDir();
                if (dir == null) {
                    throw new IllegalStateException(
                            "onde.store.mode=embedded requires onde.store.embedded-data-dir");
                }
                yield new EmbeddedConsumerCheckpointer(dir.resolve("cp"));
            }
            case "store" -> throw new IllegalStateException(
                    "onde.store.mode=store ships in v0.1.1 — wire a custom ConsumerCheckpointer"
                            + " @Bean for v0.1.0");
            default -> throw new IllegalStateException(
                    "unknown onde.store.mode: " + mode + " (expected: embedded | store)");
        };
    }

    static ProducerKeyMaterial loadKeyMaterial(OndeProperties props) {
        String type = props.signing().type();
        return switch (type) {
            case "software" -> loadSoftwareKey(props.signing().keyPath());
            case "pkcs11" -> throw new IllegalStateException(
                    "onde.signing.type=pkcs11 ships via D52 (prompt 09.16); wire a custom"
                            + " EventSigner + ProducerKeyMaterial bean pair for v0.1.0");
            default -> throw new IllegalStateException(
                    "unknown onde.signing.type: " + type + " (expected: software | pkcs11)");
        };
    }

    private static ProducerKeyMaterial loadSoftwareKey(Path keyPath) {
        if (keyPath == null) {
            throw new IllegalStateException(
                    "onde.signing.type=software requires onde.signing.key-path");
        }
        try {
            String pem = Files.readString(keyPath, StandardCharsets.UTF_8);
            PrivateKey priv = parsePrivateKeyFromPem(pem);
            PublicKey pub = parsePublicKeyFromPem(pem); // optional; second BEGIN block
            byte[] fingerprint = KeyFingerprint.fingerprint(pub);
            return new ProducerKeyMaterial(priv, pub, fingerprint);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Failed to read producer key at " + keyPath + ": " + e.getMessage(), e);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to parse producer key at " + keyPath + ": " + e.getMessage(), e);
        }
    }

    private static PrivateKey parsePrivateKeyFromPem(String pem) throws Exception {
        String body = extractPemBlock(pem, "PRIVATE KEY");
        byte[] der = Base64.getMimeDecoder().decode(body);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static PublicKey parsePublicKeyFromPem(String pem) throws Exception {
        String body = extractPemBlock(pem, "PUBLIC KEY");
        byte[] der = Base64.getMimeDecoder().decode(body);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePublic(new X509EncodedKeySpec(der));
    }

    private static String extractPemBlock(String pem, String label) {
        String begin = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        int b = pem.indexOf(begin);
        int e = pem.indexOf(end);
        if (b < 0 || e < 0) {
            throw new IllegalStateException(
                    "PEM block '" + label + "' not found — software signing requires both PRIVATE"
                            + " KEY and PUBLIC KEY blocks in one file at v0.1.0 (no separate"
                            + " public-key derivation yet)");
        }
        return pem.substring(b + begin.length(), e);
    }

    /**
     * Bundle of producer key material returned by the configurable
     * {@link #ondeProducerKeyMaterial} bean. Carries the private key (for the signer), the
     * public key (callers may want it for trust-store wiring), and the 32-byte SHA-256
     * fingerprint of the DER-encoded public key (the {@link OndeRuntime} primary identity).
     */
    public record ProducerKeyMaterial(
            PrivateKey privateKey, PublicKey publicKey, byte[] fingerprint) {}

    /** Trivial sink that drops every event — see {@link #ondeEventSink()} javadoc. */
    static final class NoOpEventSink implements EventSink {
        @Override
        public void accept(OndeEvent event) {
            // intentional no-op — applications wire their own sink for non-trivial persistence
        }
    }
}
