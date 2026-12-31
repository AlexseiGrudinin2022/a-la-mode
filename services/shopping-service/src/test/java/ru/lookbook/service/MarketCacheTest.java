package ru.lookbook.service;

import static org.mockito.Mockito.never;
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
import ru.lookbook.dto.Dto.CatalogPause;
import ru.lookbook.dto.Dto.CatalogResult;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.entity.MarketCache;
import ru.lookbook.repository.MarketRepository;
import ru.platform.Json;

/** Медленный поставщик и два одновременных читателя. */
class MarketCacheTest {
  private final MarketRepository db = Mockito.mock(MarketRepository.class);
  private static final Marketplace SOURCE = Marketplace.OZON;
  private final MarketplaceClient client = Mockito.mock(MarketplaceClient.class);
  private final Json json = new Json(new ObjectMapper());
  private final MarketCacheService cache =
      new MarketCacheService(client, db, json, Duration.ofMinutes(15), 30);

  @BeforeEach
  void configure() {
    when(db.fresh(SOURCE.label, "test")).thenReturn(Mono.empty());
    when(db.cleanup()).thenReturn(Mono.empty());
    when(db.reserve(SOURCE.label, 30)).thenReturn(Mono.just(true));
  }

  @Test
  void sharesConcurrentMissAndRechecksAfterExpiry() {
    final var wait = Sinks.<CatalogResult>one();
    final var first = new MarketCache("[]", Instant.EPOCH);
    final var last = new MarketCache("[]", Instant.now());
    when(client.search(SOURCE, "test")).thenReturn(wait.asMono())
        .thenReturn(Mono.just(new CatalogResult(List.of(), null)));
    when(db.save(SOURCE.label, "test", "[]", 60))
        .thenReturn(Mono.just(first))
        .thenReturn(Mono.just(last));
    final var read = cache.load(SOURCE, "test");
    StepVerifier.create(Mono.zip(read, read))
        .then(() -> wait.tryEmitValue(new CatalogResult(List.of(), null)))
        .expectNextMatches(t -> t.getT1() == t.getT2() && t.getT1().items().isEmpty())
        .verifyComplete();
    verify(client).search(SOURCE, "test");
    StepVerifier.create(read).expectNextMatches(result -> result.checkedAt().equals(last.checkedAt())).verifyComplete();
  }

  @Test
  void rechecksCacheOnImmediateResubscription() {
    final var first = new MarketCache("[]", Instant.EPOCH);
    final var next = new MarketCache("[]", Instant.now());
    when(db.fresh(SOURCE.label, "test")).thenReturn(Mono.just(first)).thenReturn(Mono.just(next));
    final var read = cache.load(SOURCE, "test");
    StepVerifier.create(read.concatWith(read).map(MarketCacheService.Snapshot::checkedAt))
        .expectNext(first.checkedAt(), next.checkedAt()).verifyComplete();
  }

  @Test
  void preservesFreshListingsOnCacheWriteFailure() {
    final var items = List.of(new Listing("Джемпер", "test", 1700, 4.5));
    when(client.search(SOURCE, "test")).thenReturn(Mono.just(new CatalogResult(items, null)));
    when(db.save(SOURCE.label, "test", json.write(items), 900))
        .thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(cache.load(SOURCE, "test").map(MarketCacheService.Snapshot::items))
        .expectNext(items)
        .verifyComplete();
    verify(db).reserve(SOURCE.label, 30);
  }

  @Test
  void doesNotCallStoreWhenQuotaIsExhausted() {
    when(db.reserve(SOURCE.label, 30)).thenReturn(Mono.just(false));
    StepVerifier.create(cache.load(SOURCE, "test")).verifyComplete();
    verify(client, never()).search(SOURCE, "test");
  }

  @Test
  void doesNotPersistRejectionOrSpendQuotaForAnotherQueryDuringPause() {
    final var pause = new CatalogPause(true, Instant.now().plusSeconds(120).toEpochMilli());
    when(client.search(SOURCE, "test")).thenReturn(Mono.just(new CatalogResult(List.of(), pause)));
    when(db.fresh(SOURCE.label, "other")).thenReturn(Mono.empty());
    StepVerifier.create(cache.load(SOURCE, "test").concatWith(cache.load(SOURCE, "other"))
            .map(MarketCacheService.Snapshot::pause))
        .expectNext(pause, pause)
        .verifyComplete();
    verify(db).reserve(SOURCE.label, 30);
    verify(db, never()).save(SOURCE.label, "test", "[]", 60);
    verify(client, never()).search(SOURCE, "other");
  }

  @Test
  void doesNotCacheSourceFailureAsEmptyInventory() {
    when(client.search(SOURCE, "test")).thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(cache.load(SOURCE, "test")).expectError(IllegalStateException.class).verify();
    verify(db, never()).save(SOURCE.label, "test", "[]", 60);
  }
}
