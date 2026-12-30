package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import ru.contract.ai.model.Scores;
import ru.contract.ai.model.TextBatch;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Offer;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.mapper.CatalogMapper;
import ru.platform.Peer;

/** Координация подбора при совместном обращении к модели или отказе внешних зависимостей. */
class MarketServiceTest {
  private static final String AI_PATH = "/internal/v1/similarities";
  private final Peer peer = Mockito.mock(Peer.class);
  private final NeuralMatcher model = new NeuralMatcher(peer);

  @Test
  void skipsComparisonWithoutAlternatives() {
    StepVerifier.create(model.compare("Свитер", List.of("Джемпер")))
        .expectNext(List.of())
        .verifyComplete();
    verifyNoInteractions(peer);
  }

  @Test
  void sharesConcurrentInferenceAndReleasesCompletedRequests() {
    final var waiting = Sinks.<Scores>one();
    final var texts = new TextBatch().texts(List.of("Свитер", "Джемпер", "Пуловер"));
    final var scores = List.of(0.9, 0.8);
    when(peer.post("ai-service", AI_PATH, 0, texts, Scores.class))
        .thenReturn(waiting.asMono())
        .thenReturn(Mono.just(new Scores().values(List.of(Double.NaN, 0.8))));
    final var read = model.compare("Свитер", List.of("Джемпер", "Пуловер"));
    StepVerifier.create(Mono.zip(read, read))
        .then(() -> waiting.tryEmitValue(new Scores().values(scores)))
        .expectNextMatches(pair -> pair.getT1().equals(scores) && pair.getT2().equals(scores))
        .verifyComplete();
    verify(peer).post("ai-service", AI_PATH, 0, texts, Scores.class);
    StepVerifier.create(read).expectNext(List.of()).verifyComplete();
  }

  @Test
  void preservesStyleAndSeasonInSearchLinkOnFailure() throws IOException {
    final var catalog = new ProductCatalogService(new ObjectMapper());
    final var shop = Mockito.mock(ShoppingService.class);
    final var cache = Mockito.mock(MarketCacheService.class);
    final var store = new OzonMarketplace(peer, Mockito.mock(CatalogMapper.class));
    final var service =
        new MarketService(
            Map.of(store.name(), store), shop, new ProductLinks(catalog), cache, model, new ListingRanker(catalog));
    final var offer = new Offer("knit", "Свитер", "бежевый", null, null, true);
    final var settings = new Settings(1L, List.of(), null, List.of(), List.of(offer), 1, true);
    final String prompt = "Свитер бежевый повседневный стиль зима";
    final var texts =
        new TextBatch()
            .texts(List.of(prompt, "Свитер бежевый", "Свитер бежевый повседневный стиль", "Свитер бежевый зима"));
    when(shop.settings()).thenReturn(Mono.just(settings));
    when(peer.post("ai-service", AI_PATH, 0, texts, Scores.class))
        .thenReturn(Mono.error(new IllegalStateException()));
    when(cache.load(store, prompt)).thenReturn(Mono.error(new IllegalStateException()));
    StepVerifier.create(service.matches("knit", Style.CASUAL, Air.COLD, store.name()))
        .assertNext(
            result -> {
              assertThat(result.neural()).isFalse();
              assertThat(result.choices()).isEmpty();
              assertThat(result.search()).isEqualTo(ProductLinks.search(prompt));
            })
        .verifyComplete();
    verify(cache).load(store, prompt);
  }
}
