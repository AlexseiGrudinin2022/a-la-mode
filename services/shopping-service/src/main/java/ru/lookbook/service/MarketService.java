package ru.lookbook.service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.dto.Dto.Matches;
import ru.lookbook.dto.Dto.Offer;
import ru.lookbook.entity.MarketCache;

/**
 * Собирает запрос для магазина и выбирает товары. Замена адаптера не меняет правила ранжирования.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class MarketService {
  private final Map<String, Marketplace> stores;
  private final ShoppingService shopping;
  private final ProductLinks links;
  private final MarketCacheService cache;
  private final NeuralMatcher model;
  private final ListingRanker ranker;

  public Mono<Matches> matches(
      final String product, final Style style, final Air air, final String store) {
    final var marketplace = stores.get(store);
    if (marketplace == null) {
      return Mono.error(
          new ResponseStatusException(HttpStatus.BAD_REQUEST, "Магазин не подключён."));
    }
    return shopping
        .settings()
        .map(settings -> links.offer(settings, product))
        .flatMap(offer -> select(marketplace, offer, style, air));
  }

  private Mono<Matches> select(
      final Marketplace marketplace, final Offer offer, final Style style, final Air air) {
    final String base = (offer.name() + " " + offer.keywords()).strip();
    final String fashion = style == null ? "" : style.label.toLowerCase(Locale.ROOT) + " стиль";
    final String climate =
        air == null
            ? ""
            : switch (air) {
              case COLD -> "зима";
              case COOL -> "демисезон";
              case MILD -> "";
              case WARM, HOT -> "лето";
            };
    final String prompt = String.join(" ", base, fashion, climate).strip();
    final var queries =
        List.of(base, (base + " " + fashion).strip(), (base + " " + climate).strip()).stream()
            .distinct()
            .toList();
    if (!offer.enabled()) {
      return Mono.just(fallback(marketplace, base, false));
    }
    return model
        .compare(prompt, queries)
        .flatMap(
            scores -> {
              final int best =
                  IntStream.range(0, scores.size())
                      .boxed()
                      .max(Comparator.comparingDouble(scores::get))
                      .orElse(0);
              final String query = queries.get(best);
              final var backup = fallback(marketplace, query, !scores.isEmpty());
              return cache
                  .load(marketplace, query)
                  .flatMap(snapshot -> rank(offer, air, prompt, backup, snapshot))
                  .defaultIfEmpty(backup)
                  .doOnError(e -> log.warn("Выдача недоступна: {}", e.getClass().getSimpleName()))
                  .onErrorReturn(backup);
            });
  }

  private Matches fallback(
      final Marketplace marketplace, final String query, final boolean neural) {
    return new Matches(
        marketplace.name(), marketplace.searchUrl(query), query, neural, null, List.of());
  }

  private Mono<Matches> rank(
      final Offer offer,
      final Air air,
      final String prompt,
      final Matches backup,
      final MarketCache snapshot) {
    final var items = ranker.candidates(offer, air, cache.read(snapshot));
    if (items.isEmpty()) {
      return Mono.just(backup);
    }
    return model
        .compare(prompt, items.stream().map(Listing::name).toList())
        .map(
            scores ->
                new Matches(
                    backup.marketplace(),
                    backup.search(),
                    backup.query(),
                    !scores.isEmpty(),
                    snapshot.checkedAt().toString(),
                    ranker.rank(items, scores)));
  }
}
