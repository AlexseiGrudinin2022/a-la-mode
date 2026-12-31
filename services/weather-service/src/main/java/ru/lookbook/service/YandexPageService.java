package ru.lookbook.service;

import java.io.IOException;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.config.WeatherSettings;

/** Извлекает наблюдение из страницы Яндекс Погоды через Jsoup без ключа или при сбое API. */
@Service
@RequiredArgsConstructor
class YandexPageService {
  private final WebClient http;
  private final WeatherSettings settings;
  private static final String CURRENT_TEMPERATURE =
      "[class*=AppFactTemperature_value], .fact__temp .temp__value";
  private static final String USER_AGENT = "A-la-Mode (personal wardrobe)";
  private static final Pattern DEGREES = Pattern.compile("([+\\-−]?\\d{1,2})\\s*°(?:C)?");

  /** Запрашивает страницу для координат с ограничением времени и размера. */
  Mono<Integer> read(final double latitude, final double longitude) {
    final var uri =
        UriComponentsBuilder.fromUri(settings.getPageUrl())
            .queryParam("lat", latitude)
            .queryParam("lon", longitude)
            .build()
            .toUri();
    return http.get()
        .uri(uri)
        .header("User-Agent", USER_AGENT)
        .header("Accept-Language", "ru")
        .retrieve()
        .onStatus(status -> !status.is2xxSuccessful(), response -> response.createException())
        .bodyToMono(String.class)
        .flatMap(
            html ->
                Mono.fromCallable(() -> parse(Jsoup.parse(html)))
                    .subscribeOn(Schedulers.boundedElastic()));
  }

  /** Разбирает только текущую температуру и отклоняет страницу без показания. */
  static int parse(final Document page) throws IOException {
    final var fact = page.selectFirst(CURRENT_TEMPERATURE);
    if (fact != null) {
      final var match = DEGREES.matcher(fact.text().strip());
      if (match.matches()) {
        return Integer.parseInt(match.group(1).replace('−', '-'));
      }
    }
    throw new IOException("No current observation on weather page");
  }
}
