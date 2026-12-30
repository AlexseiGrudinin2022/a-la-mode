package ru.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.reactive.function.client.WebClient;

/** Проверяет значения по умолчанию, замещение и полное отключение стартера. */
class WebConfigurationTest {
  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(WebConfiguration.class))
          .withBean(WebClient.Builder.class, WebClient::builder)
          .withBean(ServiceTokens.class, () -> Mockito.mock(ServiceTokens.class))
          .withBean(ObjectMapper.class, () -> new ObjectMapper());

  @Test
  void defaults() {
    context.run(c -> Assertions.assertThat(c).hasSingleBean(Peer.class).hasSingleBean(Json.class));
  }

  @Test
  void disabled() {
    context
        .withPropertyValues("platform.web.enabled=false")
        .run(c -> Assertions.assertThat(c).doesNotHaveBean(Peer.class).doesNotHaveBean(Json.class));
  }

  @Test
  void replaced() {
    final var peer = Mockito.mock(Peer.class);
    context
        .withBean(Peer.class, () -> peer)
        .run(c -> Assertions.assertThat(c.getBean(Peer.class)).isSameAs(peer));
  }
}
