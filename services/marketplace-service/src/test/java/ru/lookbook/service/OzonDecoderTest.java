package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Dto.Listing;

/** Проверка данных источников Ozon. Адреса и цены синтетические. */
class OzonDecoderTest {
  private final ObjectMapper json = new ObjectMapper();
  private final OzonDecoder decoder = new OzonDecoder();
  private final OzonPageParser parser = new OzonPageParser(decoder, new ProductMarkup(json, decoder));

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
    ((tools.jackson.databind.node.ObjectNode) rows.get(0)).put("isAvailable", false);
    ((tools.jackson.databind.node.ObjectNode) rows.get(2)).put("isAvailable", true);
    assertThat(decoder.fromFeed(rows))
        .extracting(Listing::url)
        .containsExactly("https://www.ozon.ru/product/13/");
  }

  @Test
  void parsesAvailableResultsWithoutInventingStockOrRating() {
    final var items =
        parser.search(
            """
<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
{"item":{"@type":"Product","name":"Свитер","url":"/product/19/","offers":{
"availability":"https://schema.org/InStock","price":"3000","priceCurrency":"RUB"}}},
{"item":{"@type":"Product","name":"Нет в наличии","url":"/product/20/","offers":{
"availability":"https://schema.org/OutOfStock","price":"200","priceCurrency":"RUB"}}}
]}</script>
<div data-index="1"><a href="/product/bini-25/"><img alt="Шапка бини"></a>1 200 ₽ В корзину</div>
<div data-index="2"><a href="/product/bini-26/"><img alt="Шапка"></a>200 ₽ Нет в наличии</div>
""").items();
    assertThat(items).extracting(Listing::price).containsExactly(3000, 1200);
    assertThat(items).allMatch(l -> l.rating() == null);
    assertThat(parser.search("<html>Без предложений</html>").items()).isEmpty();
  }

  @Test
  void rejectsJsonOffersThatContradictTheProductSkuOrUrl() {
    final String html = """
        <script type="application/ld+json">
        {"@type":"Product","name":"Свитер","url":"/product/sviter-42/","sku":"42","offers":[
          {"url":"/product/43/","price":100,"priceCurrency":"RUB","availability":"InStock"},
          {"url":"/product/42/","sku":"43","price":200,"priceCurrency":"RUB","availability":"InStock"},
          {"url":"/product/42/?ad=1","sku":"42","price":2300,"priceCurrency":"RUB","availability":"InStock"}
        ]}
        </script>
        """;
    assertThat(parser.search(html).items())
        .containsExactly(new Listing("Свитер", "https://www.ozon.ru/product/42/", 2300, null));
    assertThat(parser.search(html.replace("sviter-42", "sviter-43")).items()).isEmpty();
    assertThat(parser.product(html, OzonProductLink.query("43").orElseThrow())).isEmpty();
  }

  @Test
  void readsProductAndOfferIdentifiersFromSeparateMicrodataScopes() {
    final String html = """
        <div itemscope itemtype="https://schema.org/Product">
          <h1 itemprop="name">Пуловер</h1>
          <div itemprop="offers" itemscope itemtype="https://schema.org/Offer">
            <link itemprop="url" href="/product/88/">
            <meta itemprop="priceCurrency" content="RUB">
            <meta itemprop="price" content="400">
            <link itemprop="availability" href="https://schema.org/InStock">
          </div>
          <div itemprop="offers" itemscope itemtype="https://schema.org/Offer">
            <link itemprop="url" href="/product/77/">
            <meta itemprop="priceCurrency" content="RUB">
            <meta itemprop="price" content="2800">
            <link itemprop="availability" href="https://schema.org/InStock">
          </div>
          <link itemprop="url" href="/product/pulover-77/">
          <meta itemprop="sku" content="77">
        </div>
        """;
    assertThat(parser.search(html).items())
        .containsExactly(new Listing("Пуловер", "https://www.ozon.ru/product/77/", 2800, null));
    assertThat(parser.search(html.replace("pulover-77", "pulover-88")).items()).isEmpty();
  }

  @Test
  void acceptsVisibleStockButNeverInfersAvailabilityFromDeliveryDay() {
    final var items = parser.search("""
        <div data-index="1"><a href="/product/a-31/"><img alt="Свитер"></a>
          2 563 ₽ 81 ед осталось 4.9 3 458 отзывов 5 января</div>
        <div data-index="2"><a href="/product/32/"><img alt="Жилет"></a>200 ₽ 5 января</div>
        <div data-index="3"><a href="/product/33/"><img alt="Шарф"></a>200 ₽ 0 шт осталось В корзину</div>
        <div data-index="4"><a href="/product/34/"><img alt="Свитер"></a>200 ₽ 1 ед осталось Распродан</div>
        """).items();
    assertThat(items).containsExactly(new Listing("Свитер", "https://www.ozon.ru/product/31/", 2563, 4.9));
  }

  @Test
  void usesTheRegularPriceAndRoundsKopecksUp() {
    final var items = parser.search("""
        <div data-index="1"><a href="/product/41/"><img alt="Пуловер"></a>
          1 800 ₽ с Ozon Картой 2 100,10 ₽ без карты В корзину</div>
        <div data-index="2"><a href="/product/42/"><img alt="Шарф"></a>
          899 ₽ по карте В корзину</div>
        <div data-index="3"><a href="/product/43/"><img alt="Шапка"></a>
          <del>1 400 ₽</del> 990,50 ₽ В корзину</div>
        """).items();
    assertThat(items).containsExactly(
        new Listing("Пуловер", "https://www.ozon.ru/product/41/", 2101, null),
        new Listing("Шапка", "https://www.ozon.ru/product/43/", 991, null));
  }

  @Test
  void rejectsMalformedStockMissingTitlesAndCardOnlyPrices() throws IOException {
    final var rows = json.readTree("""
        [
          {"status":"ok","title":"Шапка","url":"/product/51/","isAvailable":true,
           "currency":"RUB","unitsLeft":"нет","priceWithoutCard":700},
          {"status":"ok","title":"Шапка","url":"/product/52/","isAvailable":true,
           "currency":"RUB","unitsLeft":1,"priceWithCard":700},
          {"status":"ok","title":null,"url":"/product/53/","isAvailable":true,
           "currency":"RUB","priceWithoutCard":700},
          {"status":"ok","title":"Шапка","url":"/product/54/","isAvailable":true,
           "currency":"USD","priceWithoutCard":700},
          {"status":"ok","title":"Шапка","url":"/product/55/","isAvailable":true,
           "currency":"RUB","unitsLeft":"1","priceWithoutCard":700,"rating":null}
        ]
        """);
    assertThat(decoder.fromFeed(rows))
        .containsExactly(new Listing("Шапка", "https://www.ozon.ru/product/55/", 700, null));
  }

  @Test
  void acceptsOnlyProductPathsOnOzonAndStripsTrackingParameters() {
    for (final String href : new String[] {
        "https://www.ozon.ru:443/product/9/", "https://x@ozon.ru/product/9/", "http://ozon.ru/product/9/",
        "//external.invalid/product/9/", "/product/0/", "/shop/../product/9/", "/product/9/extra"}) {
      assertThat(decoder.listing("Шапка", href, "700", "4.5")).as(href).isEmpty();
    }
    assertThat(decoder.listing("Шапка", "https://ozon.ru/product/hat-9/?ad=1#size", "700", "4,5"))
        .contains(new Listing("Шапка", "https://www.ozon.ru/product/9/", 700, 4.5));
  }
}
