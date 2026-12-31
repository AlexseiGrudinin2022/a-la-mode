package ru.platform;

import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

/** Проверяет, что токен для загрузки нельзя использовать в другом сервисе. */
class TokenTest {
  @Test
  void userRolesRequireAGatewayAndAnOwner() {
    final String secret = java.util.UUID.randomUUID().toString();
    final var decoder = new ServiceTokens("media-service", secret).decoder();
    final var service = new ServiceTokens("wardrobe-service", secret);
    final var gateway = new ServiceTokens("api-gateway", secret);
    StepVerifier.create(decoder.decode(service.issue("media-service", 7, "ADMIN"))).expectError().verify();
    StepVerifier.create(decoder.decode(gateway.issue("media-service", 0, "ADMIN"))).expectError().verify();
    StepVerifier.create(decoder.decode(service.issue("media-service", 7, "SERVICE")))
        .expectNextCount(1)
        .verifyComplete();
  }

  @Test
  void audienceIsMandatory() {
    final String secret = java.util.UUID.randomUUID().toString();
    final String jwt =
        new ServiceTokens("api-gateway", secret).issue("media-service", 7, "VISITOR");
    StepVerifier.create(new ServiceTokens("media-service", secret).decoder().decode(jwt))
        .expectNextMatches(v -> v.getSubject().equals("7"))
        .verifyComplete();
    StepVerifier.create(new ServiceTokens("auth-service", secret).decoder().decode(jwt))
        .expectError()
        .verify();
  }
}
