package ru.lookbook.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.CatalogPause;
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
  private final ConcurrentMap<Marketplace, CatalogPause> pauses = new ConcurrentHashMap<>();
  private final MarketplaceClient client;
  private final PendingRequests<String, Snapshot> pending = new PendingRequests<>();
  private final MarketRepository repository;
  private final Json json;
  private final long ttl;
  private final int limit;

  MarketCacheService(
      final MarketplaceClient client,
      final MarketRepository repository,
      final Json json,
      @Value("${market.ttl:15m}") final Duration ttl,
      @Value("${market.daily-limit:30}") final int limit) {
    this.client = client;
    this.repository = repository;
    this.json = json;
    this.ttl = ttl.toSeconds();
    this.limit = limit;
  }

  Mono<Snapshot> load(final Marketplace source, final String query) {
    final String key = source.label + ":" + query;
    return pending.share(
        key,
        () ->
            repository
                .fresh(source.label, query)
                .map(this::read)
                .switchIfEmpty(Mono.defer(() -> refresh(source, query))));
  }

  private Mono<Snapshot> refresh(final Marketplace source, final String query) {
    final var pause = pauses.get(source);
    if (pause != null && pause.retryAt() > Instant.now().toEpochMilli()) {
      return Mono.just(new Snapshot(List.of(), null, pause));
    }
    if (limit <= 0) {
      return Mono.empty();
    }
    return repository
        .cleanup()
        .then(repository.reserve(source.label, limit))
        .filter(Boolean::booleanValue)
        .flatMap(allowed -> client.search(source, query))
        .flatMap(result -> {
          if (result.pause() == null) {
            return save(source.label, query, result.items()).map(this::read);
          }
          final var active = pauses.merge(source, result.pause(),
              (old, next) -> old.retryAt() > next.retryAt() ? old : next);
          return Mono.just(new Snapshot(List.of(), null, active));
        });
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

  private Snapshot read(final MarketCache snapshot) {
    return new Snapshot(List.of(json.read(snapshot.payload(), Listing[].class)), snapshot.checkedAt(), null);
  }

  /** Ограничение магазина не сохраняется в PostgreSQL как пустая выдача. */
  record Snapshot(List<Listing> items, Instant checkedAt, CatalogPause pause) {}
}
