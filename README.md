# onde-sdk-java-pro-spring-boot-starter

Spring Boot 3.x auto-configuration for the Onde annotation runtime
(D47.4, prompt 09.11.0a).

**Status:** initial scaffold — replaces the deferred-to-v0.1.1
documentation-only approach previously shipped via 09.11 deviation 3.

## Quick start

```xml
<dependency>
    <groupId>io.onde</groupId>
    <artifactId>onde-sdk-java-pro-spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>
```

```yaml
onde:
  signing:
    type: software
    key-path: /var/onde/producer-key.pem
  store:
    mode: embedded
    embedded-data-dir: /var/onde/data
```

```java
@Component
public class PaymentService {
    @OndeProducer
    public void processPayment(PaymentRequest req) { ... }
}
```

See the comprehensive README sections that ship in Phase 8.

## License

Proprietary. See `LICENSE.md`.
