package ru.lookbook.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Читает текущую температуру через API Яндекс Погоды с ключом сервера. */
@Service
class YandexApiService {
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3),
      REQUEST_TIMEOUT = Duration.ofSeconds(6);
  private static final URI ENDPOINT = URI.create("https://api.weather.yandex.ru/graphql/query");
  private static final String TEMPERATURE_PATH = "/data/weatherByPoint/now/temperature";
  private static final String QUERY = "{weatherByPoint(request:{lat:%s,lon:%s}){now{temperature}}}";

  private final ObjectMapper json;
  private final String key;
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

  YandexApiService(ObjectMapper json, @Value("${YANDEX_WEATHER_KEY:}") String key) {
    this.json = json;
    this.key = key.strip();
  }

  /** Проверяет наличие непустого ключа. */
  boolean configured() {
    return !key.isBlank();
  }

  /** Запрашивает температуру для точки и проверяет числовой результат. */
  int read(double lat, double lon) throws IOException, InterruptedException {
    String query = QUERY.formatted(lat, lon);
    var call =
        HttpRequest.newBuilder(ENDPOINT)
            .timeout(REQUEST_TIMEOUT)
            .header("Content-Type", "application/json")
            .header("X-Yandex-Weather-Key", key)
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    json.writeValueAsString(Map.of("query", query))))
            .build();
    var response = client.send(call, HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() != HttpURLConnection.HTTP_OK) {
      throw new IOException("Weather API unavailable");
    }
    var value = json.readTree(response.body()).at(TEMPERATURE_PATH);
    if (!value.isNumber()) {
      throw new IOException("Missing temperature");
    }
    return (int) Math.round(value.asDouble());
  }
}
