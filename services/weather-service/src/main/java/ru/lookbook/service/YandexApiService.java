package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;

/** Получает температуру по API. Ключ передаётся только в этом запросе. */
@Service
class YandexApiService {
  private static final String QUERY = "{weatherByPoint(request:{lat:%s,lon:%s}){now{temperature}}}";
  private final WebClient http;
  private final WeatherSettings settings;
  private final String key;

  YandexApiService(
      final WebClient http,
      final WeatherSettings settings,
      @Value("${YANDEX_WEATHER_KEY:}") final String key) {
    this.http = http;
    this.settings = settings;
    this.key = key.strip();
  }

  boolean configured() {
    return !key.isBlank();
  }

  Mono<Integer> read(final double lat, final double lon) {
    return http.post()
        .uri(settings.getApiUrl())
        .header("X-Yandex-Weather-Key", key)
        .bodyValue(Map.of("query", QUERY.formatted(lat, lon)))
        .retrieve()
        .bodyToMono(JsonNode.class)
        .flatMap(data -> Temperature.read(data.at("/data/weatherByPoint/now/temperature")));
  }
}
