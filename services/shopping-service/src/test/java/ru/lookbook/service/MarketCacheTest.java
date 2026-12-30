package ru.lookbook.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.entity.MarketCache;
import ru.lookbook.repository.MarketRepository;
import ru.platform.Json;

/** Медленный поставщик и два одновременных читателя. */
class MarketCacheTest {
  private final MarketRepository db = Mockito.mock(MarketRepository.class);
  private final Marketplace source = Mockito.mock(Marketplace.class);
  private final Json json = new Json(new ObjectMapper());
  private final MarketCacheService cache = new MarketCacheService(db, json, Duration.ofMinutes(15), 30);

  @BeforeEach
  void configure() {
    when(source.name()).thenReturn("store");
    when(db.fresh("store", "test")).thenReturn(Mono.empty());
    when(db.cleanup()).thenReturn(Mono.empty());
    when(db.reserve("store", 30)).thenReturn(Mono.just(true));
  }

  @Test
  void sharesConcurrentMissAndRechecksAfterExpiry() {
    final var wait = Sinks.<List<Listing>>one();
    final var first = new MarketCache("[]", Instant.EPOCH);
    final var last = new MarketCache("[]", Instant.now());
    when(source.search("test")).thenReturn(wait.asMono()).thenReturn(Mono.just(List.of()));
    when(db.save("store", "test", "[]", 60))
        .thenReturn(Mono.just(first))
        .thenReturn(Mono.just(last));
    final var read = cache.load(source, "test");
    StepVerifier.create(Mono.zip(read, read))
        .then(() -> wait.tryEmitValue(List.of()))
        .expectNextMatches(t -> t.getT1() == first && t.getT2() == first)
        .verifyComplete();
    verify(source).search("test");
    StepVerifier.create(read).expectNext(last).verifyComplete();
  }

  @Test
  void rechecksCacheOnImmediateResubscription() {
    final var first = new MarketCache("[]", Instant.EPOCH);
    final var next = new MarketCache("[]", Instant.now());
    when(db.fresh("store", "test")).thenReturn(Mono.just(first)).thenReturn(Mono.just(next));
    final var read = cache.load(source, "test");
    StepVerifier.create(read.concatWith(read)).expectNext(first, next).verifyComplete();
  }

  @Test
  void preservesFreshListingsOnCacheWriteFailure() {
    final var items = List.of(new Listing("Джемпер", "test", 1700, 4.5));
    when(source.search("test")).thenReturn(Mono.just(items));
    when(db.save("store", "test", json.write(items), 900))
        .thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(cache.load(source, "test").map(cache::read))
        .expectNext(items)
        .verifyComplete();
    verify(db).reserve("store", 30);
  }

  @Test
  void doesNotCallStoreWhenQuotaIsExhausted() {
    when(db.reserve("store", 30)).thenReturn(Mono.just(false));
    StepVerifier.create(cache.load(source, "test")).verifyComplete();
    verify(source, Mockito.never()).search("test");
  }

  @Test
  void recordsShortNegativeCacheOnFailure() {
    final var empty = new MarketCache("[]", Instant.EPOCH);
    when(source.search("test")).thenReturn(Mono.error(new IllegalStateException()));
    when(db.save("store", "test", "[]", 60)).thenReturn(Mono.just(empty));
    StepVerifier.create(cache.load(source, "test")).expectNext(empty).verifyComplete();
    verify(source).search("test");
  }
}
