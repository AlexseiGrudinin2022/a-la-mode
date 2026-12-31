package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto.CatalogPause;

/** Проверяет маршрутизацию, изоляцию каталогов и отсутствие подмены магазина при отказе. */
class MarketplaceServiceTest {
  private static final String QUERY = "Свитер";
  private static final String WILD = "https://www.wildberries.ru/catalog/42/detail.aspx";
  private static final String YANDEX = "https://market.yandex.ru/card/belyi-sviter/43";
  private final YmlCatalogService feed = new YmlCatalogService(Duration.ofHours(1), Clock.systemUTC());

  @Test
  void isolatesLinksAndKeepsOtherStoresAvailableDuringPause(@TempDir final Path directory) throws IOException {
    final var config = new FeedCatalogConfiguration(directory);
    final var stores = new StoreDirectory("ozon,Wildberries,yandex-market,ozon");
    assertThat(stores.labels()).containsExactly("Ozon", "Wildberries", "Яндекс Маркет");
    final var blocked = mock(CatalogProvider.class);
    final var pause = new CatalogPause(true, Instant.now().plusSeconds(120).toEpochMilli());
    when(blocked.store()).thenReturn(Marketplace.OZON);
    when(blocked.find(QUERY)).thenReturn(Mono.error(new IllegalStateException()));
    when(blocked.pause()).thenReturn(Optional.of(pause));
    final var service = new MarketplaceService(stores,
        List.of(blocked, config.wildberries(feed), config.yandexMarket(feed)));
    final String xml = "<yml_catalog date=\"%s\"><shop><offers>".formatted(Instant.now())
        + offer(WILD + "?ad=1") + offer(YANDEX + "#size") + offer(WILD)
        + offer("https://www.wildberries.ru@other.invalid/catalog/44/detail.aspx")
        + offer("https://market.yandex.ru.other.invalid/card/belyi-sviter/45")
        + "</offers></shop></yml_catalog>";
    Files.writeString(directory.resolve("wildberries.yml"), xml);
    Files.writeString(directory.resolve("yandex-market.yml"), xml);
    StepVerifier.create(service.find("ozon", QUERY))
        .expectNextMatches(result -> result.pause().equals(pause) && result.items().isEmpty())
        .verifyComplete();
    verifyLink(service, "Wildberries", WILD);
    verifyLink(service, "Яндекс Маркет", YANDEX);
  }

  @Test
  void mergesYandexLinksWithAndWithoutTrailingSlash(@TempDir final Path directory) throws IOException {
    final var catalog = new FeedCatalogConfiguration(directory).yandexMarket(feed);
    final var service = new MarketplaceService(new StoreDirectory("yandex-market"), List.of(catalog));
    for (final var address : List.of(YANDEX, "https://market.yandex.ru/product--belyi-sviter/44")) {
      final String xml = "<yml_catalog date=\"%s\"><shop><offers>".formatted(Instant.now())
          + offer(address + "/?ad=1") + offer(address + "#size") + "</offers></shop></yml_catalog>";
      Files.writeString(directory.resolve("yandex-market.yml"), xml);
      verifyLink(service, "yandex-market", address);
    }
  }

  @Test
  void rejectsUnconfiguredOrMissingStores(@TempDir final Path directory) {
    final var stores = new StoreDirectory("wildberries");
    assertThatThrownBy(() -> new StoreDirectory("ozon,typo")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new MarketplaceService(stores, List.of())).isInstanceOf(IllegalStateException.class);
    final var config = new FeedCatalogConfiguration(directory);
    final var service = new MarketplaceService(stores, List.of(config.wildberries(feed)));
    StepVerifier.create(service.find("ozon", QUERY))
        .expectErrorMatches(e -> e instanceof ResponseStatusException status && status.getStatusCode().value() == 400)
        .verify();
  }

  private static void verifyLink(final MarketplaceService service, final String store, final String link) {
    StepVerifier.create(service.find(store, QUERY))
        .assertNext(result -> {
          assertThat(result.pause()).isNull();
          assertThat(result.items()).singleElement().satisfies(item -> assertThat(item.url()).isEqualTo(link));
        })
        .verifyComplete();
  }

  private static String offer(final String url) {
    return """
        <offer available="true"><url>%s</url><name>Свитер</name>
          <price>2000</price><currencyId>RUB</currencyId></offer>
        """.formatted(url);
  }
}
