package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto.Listing;

/** Проверяет всю цепочку WebClient и Jsoup на контролируемых ответах без сетевого доступа. */
class OzonPublicCatalogTest {
  private static final String QUERY = "бежевый шерстяной свитер";
  private static final String CARD = "https://www.ozon.ru/product/42/";
  private static final String JSON_LD = """
      <script type="application/ld+json">{bad}</script>
      <link rel="canonical" href="/product/sviter-42/">
      <script type="application/ld+json; charset=UTF-8">
      {"@graph":[{"@type":["Product"],"name":"Свитер", "sku":"42",
        "offers":[{"price":350,"priceCurrency":"RUB","availability":"https://schema.org/OutOfStock"},
                  {"price":2100,"priceCurrency":"RUB","availability":"https://schema.org/InStock"}],
        "aggregateRating":{"ratingValue":4.8}}]}
      </script>
      """;
  private static final String LINKS = """
      <article><a href="/product/sviter-42/?from=test">Свитер</a></article>
      <article><a href="/product/42/">Дубль</a></article>
      <article><a href="https://other.invalid/product/99/">Чужой магазин</a></article>
      <article><a href="/product/43/">Свитер</a> Нет в наличии</article>
      <article><a href="/product/44/">Свитер</a></article>
      <article><a href="/product/45/">Свитер</a></article>
      <article><a href="/product/46/">Свитер</a></article>
      """;
  private final List<String> paths = new ArrayList<>();
  private final OzonProperties settings = new OzonProperties();

  @Test
  void followsOnlyUniqueProductLinksAndSkipsMissingCards() {
    settings.setProductDelay(Duration.ofMillis(5));
    final var catalog = catalog(request -> switch (request.url().getPath()) {
      case "/search/" -> html(LINKS);
      case "/product/sviter-42/" -> html(JSON_LD);
      case "/product/44/" -> ClientResponse.create(HttpStatus.NOT_FOUND).build();
      case "/product/45/" -> ClientResponse.create(HttpStatus.GONE).build();
      default -> throw new AssertionError(request.url());
    });
    final var result = catalog.find(QUERY);
    assertThat(paths).isEmpty();
    StepVerifier.create(result)
        .assertNext(rows -> assertThat(rows).containsExactly(new Listing("Свитер", CARD, 2100, 4.8)))
        .expectComplete()
        .verify(Duration.ofSeconds(8));
    assertThat(paths).containsExactly("/search/", "/product/sviter-42/", "/product/44/", "/product/45/");
  }

  @Test
  void redirectsToTheSameSkuAndParsesMicrodata() {
    final var catalog = catalog(request -> {
      if (paths.size() == 1) {
        return redirect("/product/knit-42/");
      }
      return html("""
          <link rel="canonical" href="/product/knit-42/">
          <article itemscope itemtype="https://schema.org/Product">
          <h1 itemprop="name">Свитер</h1>
          <div itemprop="offers" itemscope itemtype="https://schema.org/Offer">
          <meta itemprop="priceCurrency" content="RUB">
          <meta itemprop="price" content="2111.01">
          <link itemprop="availability" href="https://schema.org/InStock">
          </div></article>
          """);
    });
    StepVerifier.create(catalog.find("42"))
        .assertNext(rows -> assertThat(rows).containsExactly(new Listing("Свитер", CARD, 2112, null)))
        .verifyComplete();
    assertThat(paths).containsExactly("/product/42/", "/product/knit-42/");
  }

  @Test
  void checksStockCurrencyAndIdentityInProductMetaTags() {
    final String tags = """
        <meta property="og:url" content="https://www.ozon.ru/product/42/">
        <meta property="og:type" content="product">
        <meta property="og:title" content="Свитер">
        <meta property="product:price:amount" content="2100">
        <meta property="product:price:currency" content="RUB">
        <meta property="product:availability" content="in stock">
        """;
    StepVerifier.create(catalog(request -> html(tags)).find("42"))
        .expectNext(List.of(new Listing("Свитер", CARD, 2100, null)))
        .verifyComplete();
    for (final var rejected : List.of(tags.replace("in stock", "out of stock"), tags.replace("RUB", "EUR"),
        tags.replace("/42/", "/48/"), tags.replace("og:url", "other"))) {
      StepVerifier.create(catalog(request -> html(rejected)).find("42")).expectNext(List.of()).verifyComplete();
    }
  }

  @Test
  void refusesToAttachThePriceOfANeighbourToAProduct() {
    final String mixed = """
        <article><a href="/product/12/"><img alt="Пуловер"></a>
        <a href="/product/42/">Свитер</a> 2999 ₽ В корзину</article>
        """;
    StepVerifier.create(catalog(request -> html(mixed)).find(QUERY)).expectNext(List.of()).verifyComplete();
    assertThat(paths).containsExactly("/search/");
  }

  @Test
  void blocksReplacementsAndOffSiteRedirects() {
    for (final var address : List.of("https://other.invalid/product/42/", "/product/43/", "/search/",
        "http://www.ozon.ru/product/42/", "https://www.ozon.ru:9443/product/42/")) {
      paths.clear();
      StepVerifier.create(catalog(request -> redirect(address)).find(CARD + "?from=ad"))
          .expectError(WebClientResponseException.class)
          .verify();
      assertThat(paths).containsExactly("/product/42/");
    }
  }

  @Test
  void neverConfusesAnotherSkuWithTheRequestedProduct() {
    StepVerifier.create(catalog(request -> html(JSON_LD)).find("77"))
        .expectNext(List.of())
        .verifyComplete();
    StepVerifier.create(catalog(request -> html(JSON_LD.replace("sviter-42", "sviter-77"))).find("77"))
        .expectNext(List.of())
        .verifyComplete();
  }

  @Test
  void stopsOnDeniedAccessAndSharesThePauseWithOtherQueries() {
    settings.setProductDelay(Duration.ZERO);
    final var catalog = catalog(request -> paths.size() == 1 ? html(LINKS)
        : ClientResponse.create(HttpStatus.FORBIDDEN).body("Forbidden").build());
    StepVerifier.create(catalog.find(QUERY)).expectError(WebClientResponseException.Forbidden.class).verify();
    StepVerifier.create(catalog.find("Шапка")).expectError(IllegalStateException.class).verify();
    assertThat(paths).containsExactly("/search/", "/product/sviter-42/");
  }

  @Test
  void recognizesBlockedHtmlInsteadOfExtractingProductsFromIt() {
    final var catalog = catalog(request -> html("<title>Antibot Captcha</title>" + JSON_LD));
    StepVerifier.create(catalog.find(QUERY)).expectError(OzonPageParser.BlockedPage.class).verify();
    assertThat(paths).containsExactly("/search/");
  }

  @Test
  void skipsNetworkEnrichmentForCompleteListings() {
    final var catalog = catalog(request -> html(JSON_LD + LINKS));
    StepVerifier.create(catalog.find(QUERY))
        .assertNext(rows -> assertThat(rows).containsExactly(new Listing("Свитер", CARD, 2100, 4.8)))
        .verifyComplete();
    assertThat(paths).containsExactly("/search/");
  }

  private OzonPublicCatalog catalog(final Function<ClientRequest, ClientResponse> responder) {
    final var web = new CatalogHttpConfiguration().catalogClient().mutate()
        .exchangeFunction(request -> {
          assertThat(request.url().getHost()).isEqualTo("www.ozon.ru");
          assertThat(request.url().getScheme()).isEqualTo("https");
          assertThat(request.headers().getFirst(HttpHeaders.AUTHORIZATION)).isNull();
          assertThat(request.url().toString()).doesNotContain("from=");
          paths.add(request.url().getPath());
          return Mono.just(responder.apply(request));
        }).build();
    final var decoder = new OzonDecoder();
    final var parser = new OzonPageParser(decoder, new ProductMarkup(new ObjectMapper(), decoder));
    return new OzonPublicCatalog(new OzonSourceClient(settings, web), parser, settings,
        new PublicSearchPause(settings, Clock.systemUTC()));
  }

  private static ClientResponse html(final String body) {
    return ClientResponse.create(HttpStatus.OK).header(HttpHeaders.CONTENT_TYPE, "text/html;charset=UTF-8")
        .body(body).build();
  }

  private static ClientResponse redirect(final String target) {
    return ClientResponse.create(HttpStatus.TEMPORARY_REDIRECT).header(HttpHeaders.LOCATION, target).build();
  }
}
