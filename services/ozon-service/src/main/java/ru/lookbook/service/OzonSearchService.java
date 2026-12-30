package ru.lookbook.service;

import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Dto.Listing;

/** Выбирает единственный источник. Сбой бесплатного источника не запускает платный запрос. */
@Service
@Slf4j
@RequiredArgsConstructor
public class OzonSearchService {
  private static final int MAX_QUERY = 512;
  private static final int MAX_ITEMS = 100;
  private final OzonProperties settings;
  private final OzonSourceClient client;
  private final OzonDecoder decoder;
  private final YmlCatalogService feed;
  private final PublicSearchPause pause;

  /** Возвращает уникальные карточки, отделяя пустой результат от ошибки источника. */
  public Mono<List<Listing>> find(final String query) {
    if (query == null || query.isBlank() || query.length() > MAX_QUERY) {
      return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте поисковую фразу."));
    }
    return Mono.defer(() -> download(query.strip()))
        .map(OzonSearchService::unique)
        .doOnError(e -> log.warn("Каталог Ozon недоступен: {}", e instanceof WebClientResponseException web
            ? web.getStatusCode().toString() : e.getClass().getSimpleName()))
        .onErrorMap(e -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Каталог временно недоступен."));
  }

  private Mono<List<Listing>> download(final String query) {
    if (!settings.getFeedUrl().isBlank()) {
      return client.feed()
          .publishOn(Schedulers.boundedElastic())
          .map(body -> feed.select(body, query));
    }
    if (!settings.getApifyToken().isBlank()) {
      return client.apify(query)
          .publishOn(Schedulers.boundedElastic())
          .map(decoder::fromFeed);
    }
    return client.publicPage(query)
        .publishOn(Schedulers.boundedElastic())
        .map(decoder::fromPage)
        .transform(pause::protect);
  }

  private static List<Listing> unique(final List<Listing> items) {
    final var results = new LinkedHashMap<String, Listing>();
    for (final var item : items) {
      results.putIfAbsent(item.url(), item);
      if (results.size() >= MAX_ITEMS) {
        break;
      }
    }
    return List.copyOf(results.values());
  }
}
