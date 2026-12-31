package ru.lookbook.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.platform.Peer;

/** Норма для города из общих настроек. При остановке погоды не выдумываем температуру. */
@Service
@RequiredArgsConstructor
class ClimateClient {
  private final Peer peer;
  private String cachedCity;
  private Mono<Dto.Weather> cached;

  /** Время жизни рассчитано по часовому поясу города. Ошибки не удерживаются в кэше. */
  Mono<Optional<Dto.Weather>> normal(final String city) {
    return Mono.defer(() -> forCity(city))
        .map(Optional::of)
        .defaultIfEmpty(Optional.empty())
        .onErrorReturn(Optional.empty());
  }

  /**
   * Кэшируется один общедоступный результат. Личные координаты и учётные записи в него не входят.
   */
  private synchronized Mono<Dto.Weather> forCity(final String city) {
    if (!city.equals(cachedCity)) {
      final String path =
          "/internal/v1/normal?city=" + UriUtils.encodeQueryParam(city, StandardCharsets.UTF_8);
      cachedCity = city;
      cached =
          Mono.defer(() -> peer.get("weather-service", path, 0, Dto.Weather.class))
              .cache(
                  value -> Duration.ofSeconds(value.refreshInSeconds()),
                  error -> Duration.ZERO,
                  () -> Duration.ZERO);
    }
    return cached;
  }
}
