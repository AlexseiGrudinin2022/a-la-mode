package ru.lookbook.service;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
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
class MarketCacheService {
  private static final Duration EMPTY_TTL = Duration.ofMinutes(1);
  private final ConcurrentMap<String, Mono<MarketCache>> pending = new ConcurrentHashMap<>();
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
    return Mono.defer(
        () ->
            pending.computeIfAbsent(
                key,
                k ->
                    repository
                        .fresh(source.name(), query)
                        .switchIfEmpty(Mono.defer(() -> refresh(source, query)))
                        .doFinally(signal -> pending.remove(k))
                        .cache()));
  }

  private Mono<MarketCache> refresh(final Marketplace source, final String query) {
    if (limit <= 0) {
      return Mono.empty();
    }
    return repository
        .cleanup()
        .then(repository.reserve(source.name(), limit))
        .filter(Boolean::booleanValue)
        .flatMap(allowed -> source.search(query).onErrorReturn(List.of()))
        .flatMap(
            rows ->
                repository.save(
                    source.name(),
                    query,
                    json.write(rows.stream().limit(100).toList()),
                    rows.isEmpty() ? EMPTY_TTL.toSeconds() : ttl));
  }

  List<Listing> read(final MarketCache snapshot) {
    return List.of(json.read(snapshot.payload(), Listing[].class));
  }
}
