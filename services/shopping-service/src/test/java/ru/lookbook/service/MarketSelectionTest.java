package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.dto.Dto.Offer;

/** Контракт предложения и сравнение для прогулки в холодную погоду. Адреса и цены синтетические. */
class MarketSelectionTest {
  private final ObjectMapper json = new ObjectMapper();

  @Test
  void checksSeasonEvenWhenTheTitleMentionsWarmMaterial() throws IOException {
    final var ranker = new ListingRanker(new ProductCatalogService(json));
    final var offer = new Offer("knit", "Свитер", "бежевый", null, null, true);
    final var warm = new Listing("Тёплый свитер", "warm", 3200, null);
    final var rows =
        List.of(
            new Listing("Свитер летний из тонкой шерсти", "summer", 900, 4.8),
            new Listing("Пряжа для свитера", "yarn", 250, 4.5),
            new Listing("Свитер для кошки", "pet", 490, 4.2),
            new Listing("Пуловер бежевый", "free", 0, 5.0),
            new Listing("Пуловер бежевый", "invalid", 990, Double.NaN),
            warm);
    assertThat(ranker.candidates(offer, Air.COLD, rows)).containsExactly(warm);
    assertThat(ranker.candidates(offer, Air.HOT, List.of(warm))).isEmpty();
  }

  @Test
  void blocksWrongSeasonCategoryColorAndBudgetBeforeInference() throws IOException {
    final var ranker = new ListingRanker(new ProductCatalogService(json));
    final var offer = new Offer("knit", "Свитер", "бежевый", 5000, 4.5, true);
    final var a = new Listing("Джемпер бежевый шерстяной", "a", 3600, 4.8);
    final var b = new Listing("Свитер бежевый тёплый", "b", 2900, 4.9);
    final var rows =
        ranker.candidates(
            offer,
            Air.COLD,
            List.of(
                new Listing("Куртка бежевая зимняя", "c", 1700, 4.9),
                new Listing("Свитер бежевый летний сетка", "d", 800, 5.0),
                new Listing("Свитер тёмно-серый", "e", 900, 5.0),
                new Listing("Пуловер бежевый", "f", 5200, 4.9),
                new Listing("Пуловер", "g", 2000, null),
                a,
                b,
                b));
    assertThat(rows).containsExactly(a, b);
    assertThat(ranker.rank(rows, List.of(0.92, 0.64))).containsExactly(a, b);
    assertThat(ranker.rank(rows, List.of())).containsExactly(b, a);
  }
}
