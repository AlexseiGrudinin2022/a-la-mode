package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto.Listing;

/** Поднимает поставщика на случайном локальном порту. Боевые ключи и DNS не нужны. */
class OzonSearchServiceTest {
  private static final String QUERY = "Бежевый тёплый свитер";
  private final OzonProperties settings = new OzonProperties();
  private final OzonDecoder decoder = new OzonDecoder();
  private final OzonPageParser parser = new OzonPageParser(decoder, new ProductMarkup(new ObjectMapper(), decoder));
  private final OzonSourceClient client =
      new OzonSourceClient(settings, new CatalogHttpConfiguration().catalogClient());
  private final Clock clock = Clock.systemUTC();
  private final OzonSearchService ozon =
      new OzonSearchService(
          settings, client, decoder, new YmlCatalogService(java.time.Duration.ofHours(1), clock),
          new OzonPublicCatalog(client, parser, settings, new PublicSearchPause(settings, clock)));
  private final MarketplaceService catalog =
      new MarketplaceService(new StoreDirectory("ozon"), java.util.List.of(ozon));
  private final AtomicReference<String> request = new AtomicReference<>();
  private final AtomicReference<String> xml = new AtomicReference<>();
  private HttpServer server;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext("/feed", exchange -> {
      try (exchange) {
        request.set(exchange.getRequestURI().toString());
        final var data = xml.get().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/xml; charset=utf-8");
        exchange.sendResponseHeaders(200, data.length);
        exchange.getResponseBody().write(data);
      }
    });
    server.createContext("/denied", exchange -> {
      try (exchange) {
        exchange.sendResponseHeaders(403, -1);
      }
    });
    server.start();
    settings.setFeedUrl("http://localhost:" + server.getAddress().getPort() + "/feed");
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void refreshesSupplierResultsAndDoesNotSendQuery() {
    xml.set(feed(Instant.now(), "true"));
    final var sweater = new Listing("Тёплый свитер бежевый", "https://www.ozon.ru/product/42/", 2400, 4.9);
    StepVerifier.create(catalog.find("ozon", QUERY))
        .assertNext(rows -> assertThat(rows.items()).containsExactly(sweater))
        .verifyComplete();
    assertThat(request.get()).isEqualTo("/feed");
    xml.set(feed(Instant.now(), "false"));
    StepVerifier.create(catalog.find("ozon", QUERY))
        .assertNext(rows -> assertThat(rows.items()).isEmpty())
        .verifyComplete();
  }

  @Test
  void rejectsStaleAndBlockedSources() {
    xml.set(feed(Instant.now().minusSeconds(7200), "true"));
    verifyUnavailable();
    xml.set("<html>Проверка доступа</html>");
    verifyUnavailable();
    settings.setFeedUrl(settings.getFeedUrl().replace("/feed", "/denied"));
    verifyUnavailable();
  }

  @Test
  void rejectsArbitraryLocalPathsWithoutFallingBackToAnotherSource() {
    settings.setFeedUrl("file:///tmp/other.yml");
    verifyUnavailable();
    assertThat(request.get()).isNull();
  }

  @Test
  void rejectsBlankQueriesBeforeNetwork() {
    StepVerifier.create(catalog.find("ozon", "   "))
        .expectErrorMatches(e -> e instanceof ResponseStatusException failure
            && failure.getStatusCode() == HttpStatus.BAD_REQUEST)
        .verify();
    assertThat(request.get()).isNull();
  }

  @Test
  void allowsRedirectsOnlyToTheSamePublicSearch() {
    assertThat(OzonSourceClient.searchRedirect(URI.create("https://www.ozon.ru/search/?text=test"))).isTrue();
    for (final var address : new String[] {
        "http://www.ozon.ru/search/", "https://www.ozon.ru@evil.invalid/search/",
        "https://www.ozon.ru:9443/search/", "https://www.ozon.ru/other/", "https://evil.invalid/search/"}) {
      assertThat(OzonSourceClient.searchRedirect(URI.create(address))).isFalse();
    }
  }

  private void verifyUnavailable() {
    StepVerifier.create(catalog.find("ozon", QUERY))
        .expectErrorMatches(e -> e instanceof ResponseStatusException failure
            && failure.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE)
        .verify();
  }

  private static String feed(final Instant date, final String available) {
    return """
        <yml_catalog date="%s"><shop><offers>
        <offer available="%s"><name>Тёплый свитер бежевый</name>
          <url>https://www.ozon.ru/product/sviter-42/?from=test</url><rating>4.9</rating>
          <currencyId>RUB</currencyId><price>2400</price><count>2</count></offer>
        <offer available="true"><name>Свитер</name><url>https://other.invalid/product/99/</url>
          <currencyId>RUB</currencyId><price>100</price></offer>
        <offer available="true"><name>Свитер</name><url>/product/23/</url>
          <currencyId>RUB</currencyId><price>500</price><count>0</count></offer>
        <offer available="true"><name>Свитер</name><url>/product/24/</url>
          <currencyId>USD</currencyId><price>10</price></offer>
        <offer available="true"><name>Шапка</name><url>/product/25/</url>
          <currencyId>RUB</currencyId><price>600</price></offer>
        </offers></shop></yml_catalog>
        """.formatted(date, available);
  }
}
