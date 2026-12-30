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
  private final OzonDecoder decoder = new OzonDecoder(json);

  @Test
  void filtersUnavailableAndExternalUrlsAndTracksReplacement() throws IOException {
    final var rows =
        json.readTree(
            """
            [
              {"status":"ok","title":"Свитер","url":"https://www.ozon.ru/product/a-11/?ad=1",
              "isAvailable":true,"priceWithoutCard":2300,"rating":4.8,"currency":"RUB"},
              {"status":"ok","title":"Свитер","url":"https://ozon.ru.evil.invalid/product/12/",
              "isAvailable":true,"priceWithoutCard":2000,"currency":"RUB"},
              {"status":"ok","title":"Свитер","url":"/product/13/",
              "isAvailable":false,"priceWithoutCard":1800,"currency":"RUB"},
              {"status":"ok","title":"Свитер","url":"/product/14/",
              "isAvailable":true,"unitsLeft":0,"priceWithoutCard":1800,"currency":"RUB"},
              {"status":"removed","title":"Свитер","url":"/product/15/",
              "isAvailable":true,"priceWithoutCard":1800,"currency":"RUB"}
            ]
            """);
    assertThat(decoder.fromFeed(rows))
        .containsExactly(new Listing("Свитер", "https://www.ozon.ru/product/11/", 2300, 4.8));
    ((com.fasterxml.jackson.databind.node.ObjectNode) rows.get(0)).put("isAvailable", false);
    ((com.fasterxml.jackson.databind.node.ObjectNode) rows.get(2)).put("isAvailable", true);
    assertThat(decoder.fromFeed(rows))
        .extracting(Listing::url)
        .containsExactly("https://www.ozon.ru/product/13/");
  }

  @Test
  void parsesAvailableResultsWithoutInventingStockOrRating() {
    final var items =
        decoder.fromPage(
            """
<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
{"item":{"@type":"Product","name":"Свитер","url":"/product/19/","offers":{
"availability":"https://schema.org/InStock","price":"3000","priceCurrency":"RUB"}}},
{"item":{"@type":"Product","name":"Нет в наличии","url":"/product/20/","offers":{
"availability":"https://schema.org/OutOfStock","price":"200","priceCurrency":"RUB"}}}
]}</script>
<div data-index="1"><a href="/product/bini-25/"><img alt="Шапка бини"></a>1 200 ₽ В корзину</div>
<div data-index="2"><a href="/product/bini-26/"><img alt="Шапка"></a>200 ₽ Нет в наличии</div>
""");
    assertThat(items).extracting(Listing::price).containsExactly(3000, 1200);
    assertThat(items).allMatch(l -> l.rating() == null);
    assertThat(decoder.fromPage("<html>Проверка доступа</html>")).isEmpty();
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
