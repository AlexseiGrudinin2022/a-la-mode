package ru.lookbook.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.entity.MarketCache;
import ru.lookbook.repository.MarketRepository;
import ru.platform.Json;

/**
 * Один запрос на магазин и фразу. Отрицательный ответ кешируется недолго, старые карточки не
 * выдаются.
 */
@Service
@Slf4j
class MarketCacheService {
  private static final Duration EMPTY_TTL = Duration.ofMinutes(1);
  private static final int MAX_ITEMS = 100;
  private final PendingRequests<String, MarketCache> pending = new PendingRequests<>();
  private final MarketRepository repository;
  private final Json json;
  private final long ttl;
  private final int limit;

  MarketCacheService(
      final MarketRepository repository,
      final Json json,
      @Value("${market.ttl:15m}") final Duration ttl,
      @Value("${market.daily-limit:30}") final int limit) {
    this.repository = repository;
    this.json = json;
    this.ttl = ttl.toSeconds();
    this.limit = limit;
  }

  Mono<MarketCache> load(final Marketplace source, final String query) {
    final String key = source.name() + ":" + query;
    return pending.share(
        key,
        () ->
            repository
                .fresh(source.name(), query)
                .switchIfEmpty(Mono.defer(() -> refresh(source, query))));
  }

  private Mono<MarketCache> refresh(final Marketplace source, final String query) {
    if (limit <= 0) {
      return Mono.empty();
    }
    return repository
        .cleanup()
        .then(repository.reserve(source.name(), limit))
        .filter(Boolean::booleanValue)
        .flatMap(
            allowed ->
                Mono.defer(() -> source.search(query))
                    .doOnError(e -> log.warn("Каталог недоступен: {}", e.getClass().getSimpleName()))
                    .onErrorReturn(List.of())
                    .defaultIfEmpty(List.of()))
        .flatMap(rows -> save(source.name(), query, rows));
  }

  /** Сбой записи после учёта квоты не должен скрывать результат выполненного запроса. */
  private Mono<MarketCache> save(final String source, final String query, final List<Listing> rows) {
    final String payload = json.write(rows.stream().limit(MAX_ITEMS).toList());
    final long seconds = rows.isEmpty() ? EMPTY_TTL.toSeconds() : ttl;
    final Instant checkedAt = Instant.now();
    return Mono.defer(() -> repository.save(source, query, payload, seconds))
        .doOnError(e -> log.warn("Не удалось записать кеш: {}", e.getClass().getSimpleName()))
        .onErrorReturn(new MarketCache(payload, checkedAt));
  }

  List<Listing> read(final MarketCache snapshot) {
    return List.of(json.read(snapshot.payload(), Listing[].class));
  }
}
