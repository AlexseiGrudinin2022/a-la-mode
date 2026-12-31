package ru.lookbook.service;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto.CatalogPause;
import ru.lookbook.dto.Dto.CatalogResult;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.entity.MarketCache;
import ru.lookbook.repository.MarketRepository;
import ru.lookbook.repository.MarketUsageRepository;
import ru.platform.Json;
import tools.jackson.databind.ObjectMapper;

/** Медленный поставщик и два одновременных читателя. */
class MarketCacheTest {
  private final MarketRepository db = Mockito.mock(MarketRepository.class);
  private final MarketUsageRepository usage = Mockito.mock(MarketUsageRepository.class);
  private static final Marketplace SOURCE = Marketplace.OZON;
  private static final MarketCache.Key KEY = new MarketCache.Key(SOURCE.label, "test");
  private final MarketplaceClient client = Mockito.mock(MarketplaceClient.class);
  private final Json json = new Json(new ObjectMapper());
  private final MarketCacheService cache =
      new MarketCacheService(client, db, usage, json, Duration.ofMinutes(15), 30);

  @BeforeEach
  void configure() {
    when(db.findByIdAndExpiresAtAfter(Mockito.eq(KEY), Mockito.any())).thenReturn(Mono.empty());
    when(usage.reserve(Mockito.eq(SOURCE.label), Mockito.any(LocalDate.class), Mockito.eq(30)))
        .thenReturn(Mono.just(true));
  }

  @Test
  void sharesConcurrentMissAndRechecksAfterExpiry() {
    final var wait = Sinks.<CatalogResult>one();
    when(client.search(SOURCE, "test")).thenReturn(wait.asMono())
        .thenReturn(Mono.just(new CatalogResult(List.of(), null)));
    when(db.upsert(Mockito.eq(SOURCE.label), Mockito.eq("test"), Mockito.eq("[]"), Mockito.any(), Mockito.any()))
        .thenReturn(Mono.empty());
    final var read = cache.load(SOURCE, "test");
    StepVerifier.create(Mono.zip(read, read))
        .then(() -> wait.tryEmitValue(new CatalogResult(List.of(), null)))
        .expectNextMatches(t -> t.getT1() == t.getT2() && t.getT1().items().isEmpty())
        .verifyComplete();
    verify(client).search(SOURCE, "test");
    final var checked = ArgumentCaptor.forClass(Instant.class);
    final var expires = ArgumentCaptor.forClass(Instant.class);
    verify(db).upsert(Mockito.eq(SOURCE.label), Mockito.eq("test"), Mockito.eq("[]"),
        checked.capture(), expires.capture());
    Assertions.assertEquals(checked.getValue().plusSeconds(60), expires.getValue());
    verify(db, never()).deleteByExpiresAtLessThanEqual(Mockito.any());
    verify(usage, never()).deleteByIdDayBefore(Mockito.any());
    StepVerifier.create(read).expectNextCount(1).verifyComplete();
    verify(client, Mockito.times(2)).search(SOURCE, "test");
  }

  @Test
  void rechecksCacheOnImmediateResubscription() {
    final var first = new MarketCache.Entry("[]", Instant.EPOCH);
    final var next = new MarketCache.Entry("[]", Instant.now());
    when(db.findByIdAndExpiresAtAfter(Mockito.eq(KEY), Mockito.any()))
        .thenReturn(Mono.just(first)).thenReturn(Mono.just(next));
    final var read = cache.load(SOURCE, "test");
    StepVerifier.create(read.concatWith(read).map(MarketCacheService.Snapshot::checkedAt))
        .expectNext(first.checkedAt(), next.checkedAt()).verifyComplete();
    Mockito.verifyNoInteractions(usage, client);
  }

  @Test
  void preservesFreshListingsOnCacheWriteFailure() {
    final var items = List.of(new Listing("Джемпер", "test", 1700, 4.5));
    when(client.search(SOURCE, "test")).thenReturn(Mono.just(new CatalogResult(items, null)));
    when(db.upsert(Mockito.eq(SOURCE.label), Mockito.eq("test"), Mockito.eq(json.write(items)),
            Mockito.any(), Mockito.any()))
        .thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(cache.load(SOURCE, "test").map(MarketCacheService.Snapshot::items))
        .expectNext(items)
        .verifyComplete();
    verify(usage).reserve(Mockito.eq(SOURCE.label), Mockito.any(LocalDate.class), Mockito.eq(30));
  }

  @Test
  void doesNotCallStoreWhenQuotaIsExhausted() {
    when(usage.reserve(Mockito.eq(SOURCE.label), Mockito.any(LocalDate.class), Mockito.eq(30)))
        .thenReturn(Mono.just(false));
    StepVerifier.create(cache.load(SOURCE, "test")).verifyComplete();
    verify(client, never()).search(SOURCE, "test");
  }

  @Test
  void doesNotPersistRejectionOrSpendQuotaForAnotherQueryDuringPause() {
    final var pause = new CatalogPause(true, Instant.now().plusSeconds(120).toEpochMilli());
    when(client.search(SOURCE, "test")).thenReturn(Mono.just(new CatalogResult(List.of(), pause)));
    when(db.findByIdAndExpiresAtAfter(Mockito.eq(new MarketCache.Key(SOURCE.label, "other")), Mockito.any()))
        .thenReturn(Mono.empty());
    StepVerifier.create(cache.load(SOURCE, "test").concatWith(cache.load(SOURCE, "other"))
            .map(MarketCacheService.Snapshot::pause))
        .expectNext(pause, pause)
        .verifyComplete();
    verify(usage).reserve(Mockito.eq(SOURCE.label), Mockito.any(LocalDate.class), Mockito.eq(30));
    verify(db, never()).upsert(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
    verify(client, never()).search(SOURCE, "other");
  }

  @Test
  void doesNotCacheSourceFailureAsEmptyInventory() {
    when(client.search(SOURCE, "test")).thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(cache.load(SOURCE, "test")).expectError(IllegalStateException.class).verify();
    verify(db, never()).upsert(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
  }
}
