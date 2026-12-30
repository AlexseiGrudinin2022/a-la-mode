package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto;
import ru.platform.Peer;

/** Нет подставной температуры при недоступности погодного сервиса и нет смешения городов. */
class ClimateClientTest {
  @Test
  void cachesOnlySuccessfulResponsesForTheSameCity() {
    final var peer = Mockito.mock(Peer.class);
    final var test = new ClimateClient(peer);
    final var data = new Dto.Weather("Paris", 6, Season.WINTER, "", 6, "NORMAL", "2026-01-03", 900);
    Mockito.when(
            peer.get("weather-service", "/internal/v1/normal?city=Paris", 0, Dto.Weather.class))
        .thenReturn(Mono.error(new IllegalStateException()))
        .thenReturn(Mono.just(data));
    Mockito.when(peer.get("weather-service", "/internal/v1/normal?city=Rome", 0, Dto.Weather.class))
        .thenReturn(Mono.empty());
    assertThat(test.normal("Paris").block()).isEmpty();
    assertThat(test.normal("Paris").block()).contains(data);
    assertThat(test.normal("Paris").block()).contains(data);
    Mockito.verify(peer, Mockito.times(2))
        .get("weather-service", "/internal/v1/normal?city=Paris", 0, Dto.Weather.class);
    assertThat(test.normal("Rome").block()).isEmpty();
  }
}
