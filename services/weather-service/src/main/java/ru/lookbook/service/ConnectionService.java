package ru.lookbook.service;

import java.net.URI;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;
import ru.lookbook.dto.Dto;

/** Не объявляет сеть отключённой из-за сбоя одного поставщика. */
@Service
public class ConnectionService {
  private final WebClient http;
  private final WeatherSettings settings;
  private final Mono<Dto.Connection> status;

  public ConnectionService(
      final WebClient http, final WeatherSettings settings, final YandexApiService api) {
    this.http = http;
    this.settings = settings;
    status =
        Mono.defer(
                () -> {
                  final Mono<Boolean> first =
                      api.configured() ? probe(settings.getApiUrl()) : Mono.empty();
                  return first
                      .switchIfEmpty(probe(settings.getPageUrl()))
                      .switchIfEmpty(
                          settings.isBackupEnabled()
                              ? probe(settings.getBackupUrl())
                              : Mono.empty())
                      .defaultIfEmpty(false)
                      .map(Dto.Connection::new);
                })
            .cache(
                result -> result.connected() ? settings.getOnlineTtl() : settings.getOfflineTtl(),
                error -> settings.getOfflineTtl(),
                settings::getOfflineTtl);
  }

  /** Любой HTTP-ответ подтверждает наличие сети. Доступность показания проверяется отдельно. */
  private Mono<Boolean> probe(final URI endpoint) {
    return Mono.defer(
            () -> http.head().uri(endpoint).exchangeToMono(r -> r.releaseBody().thenReturn(true)))
        .timeout(settings.getProbeTimeout())
        .onErrorResume(Exception.class, error -> Mono.empty());
  }

  public Mono<Dto.Connection> status() {
    return status;
  }
}
