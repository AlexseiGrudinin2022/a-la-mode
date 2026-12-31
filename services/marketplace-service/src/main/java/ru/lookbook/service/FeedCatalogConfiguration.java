package ru.lookbook.service;

import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Для нового файлового каталога достаточно описать путь, домен и формат ссылки на товар. */
@Configuration(proxyBeanMethods = false)
class FeedCatalogConfiguration {
  private final Path feeds;

  FeedCatalogConfiguration(@Value("${market.directory:/run/marketplace}") final Path feeds) {
    this.feeds = feeds;
  }

  @Bean
  CatalogProvider wildberries(final YmlCatalogService catalog) {
    return new FeedCatalogProvider(
        Marketplace.WILDBERRIES, feeds.resolve("wildberries.yml"), "www.wildberries.ru",
        Pattern.compile("/catalog/[1-9][0-9]{0,18}/detail\\.aspx"), catalog);
  }

  @Bean
  CatalogProvider yandexMarket(final YmlCatalogService catalog) {
    return new FeedCatalogProvider(
        Marketplace.YANDEX_MARKET, feeds.resolve("yandex-market.yml"), "market.yandex.ru",
        Pattern.compile("/(?:card/[a-zA-Z0-9_-]+|product--[a-zA-Z0-9-]+)/[1-9][0-9]{0,18}/?"), catalog);
  }
}
