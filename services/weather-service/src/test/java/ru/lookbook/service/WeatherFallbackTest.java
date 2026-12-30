package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;

/** Локальные HTTP-заглушки проверяют порядок запросов, реальные форматы и изоляцию ключа. */
class WeatherFallbackTest {
  private final WeatherSettings settings = new WeatherSettings();
  private final WebClient http =
      new ru.lookbook.WeatherServiceApplication().weatherClient(WebClient.builder(), settings);
  private final List<String> calls = new CopyOnWriteArrayList<>();
  private final Map<String, String> responses = new ConcurrentHashMap<>();
  private final LocationService.Point point =
      new LocationService.Point(55.76, 37.61, "Москва", ZoneOffset.UTC);
  private HttpServer server;

  @BeforeEach
  void start() throws IOException {
    server =
        HttpServer.create(new InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          final var path = exchange.getRequestURI().getPath();
          final var key = exchange.getRequestHeaders().getFirst("X-Yandex-Weather-Key");
          calls.add(path + (key == null ? "" : "#key"));
          final String body = responses.get(path);
          if (body == null) {
            exchange.sendResponseHeaders(503, -1);
          } else {
            if ("/page".equals(path)) {
              // Реальная страница возвращает заголовки больше стандартного лимита Netty.
              exchange.getResponseHeaders().set("X-Long-Header", "x".repeat(12 * 1024));
            }
            final var data = body.getBytes(StandardCharsets.UTF_8);
            exchange
                .getResponseHeaders()
                .set(
                    "Content-Type",
                    "/page".equals(path) ? "text/html;charset=UTF-8" : "application/json");
            exchange.sendResponseHeaders(200, data.length);
            exchange.getResponseBody().write(data);
          }
          exchange.close();
        });
    server.start();
    final String base =
        "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
    settings.setApiUrl(URI.create(base + "/api"));
    settings.setPageUrl(URI.create(base + "/page"));
    settings.setBackupUrl(URI.create(base + "/backup"));
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private ObservationService service(final String key) {
    return new ObservationService(
        new YandexPageService(http, settings),
        new YandexApiService(http, settings, key),
        new OpenMeteoService(http, settings),
        Clock.systemUTC(),
        settings);
  }

  @Test
  void brokenApiFallsBackToPage() {
    responses.put("/api", "{}");
    responses.put("/page", "<span class='AppFactTemperature_value'>−4°</span>");
    final var sample = service("fake").current(point).block();
    assertThat(sample.source()).isEqualTo("YANDEX_PAGE");
    assertThat(sample.temperature()).isEqualTo(-4);
    assertThat(calls).containsExactly("/api#key", "/page");
  }

  @Test
  void noKeyAndBadPageTrySecondProviderOnce() {
    responses.put("/page", "<p>+21°</p>");
    responses.put(
        "/backup",
        """
        {"current_units":{"temperature_2m":"°C"},"current":{"temperature_2m":0.0}}
        """);
    final var weather = service("");
    final var pair = Mono.zip(weather.current(point), weather.current(point)).block();
    assertThat(pair.getT1().source()).isEqualTo("OPEN_METEO");
    assertThat(pair.getT1().temperature()).isZero();
    assertThat(pair.getT2()).isEqualTo(pair.getT1());
    assertThat(calls).containsExactly("/page", "/backup");
  }

  @Test
  void rejectsWrongUnitsAfterTwoFailures() {
    responses.put(
        "/backup",
        """
        {"current_units":{"temperature_2m":"°F"},"current":{"temperature_2m":32}}
        """);
    assertThat(service("fake").current(point).block().source()).isEqualTo("NORMAL");
    assertThat(calls).containsExactly("/api#key", "/page", "/backup");
  }

  @Test
  void backupCanBeDisabled() {
    settings.setBackupEnabled(false);
    assertThat(service("").current(point).block().source()).isEqualTo("NORMAL");
    assertThat(calls).containsExactly("/page");
  }
}
