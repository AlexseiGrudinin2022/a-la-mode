package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;

/** Резервный источник текущей температуры по координатам без передачи ключа Яндекса. */
@Service
@RequiredArgsConstructor
class OpenMeteoService {
  private final WebClient http;
  private final WeatherSettings settings;

  Mono<Integer> read(final double lat, final double lon) {
    final var uri =
        UriComponentsBuilder.fromUri(settings.getBackupUrl())
            .queryParam("latitude", lat)
            .queryParam("longitude", lon)
            .queryParam("current", "temperature_2m")
            .queryParam("temperature_unit", "celsius")
            .build()
            .toUri();
    return http.get()
        .uri(uri)
        .retrieve()
        .bodyToMono(JsonNode.class)
        .filter(body -> "°C".equals(body.at("/current_units/temperature_2m").asText()))
        .flatMap(body -> Temperature.read(body.at("/current/temperature_2m")));
  }
}
