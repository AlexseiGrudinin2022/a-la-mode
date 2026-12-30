package ru.platform;

import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

/** Проверяет, что токен для загрузки нельзя использовать в другом сервисе. */
class TokenTest {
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
