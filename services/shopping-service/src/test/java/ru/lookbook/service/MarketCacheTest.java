package ru.lookbook.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
  @Test
  void sharesConcurrentMissAndRechecksAfterExpiry() {
    final var db = Mockito.mock(MarketRepository.class);
    final var source = Mockito.mock(Marketplace.class);
    final var json = new Json(new ObjectMapper());
    final var cache = new MarketCacheService(db, json, Duration.ofMinutes(15), 30);
    final var wait = Sinks.<List<Listing>>one();
    final var first = new MarketCache("[]", Instant.EPOCH);
    final var last = new MarketCache("[]", Instant.now());
    when(source.name()).thenReturn("store");
    when(db.fresh("store", "test")).thenReturn(Mono.empty());
    when(db.cleanup()).thenReturn(Mono.empty());
    when(db.reserve("store", 30)).thenReturn(Mono.just(true));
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
}
