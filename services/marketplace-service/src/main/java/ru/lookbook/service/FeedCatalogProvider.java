package ru.lookbook.service;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.Listing;

/** Читает файл только своего магазина и пропускает только прямые HTTPS-ссылки на товары. */
record FeedCatalogProvider(
    Marketplace store, Path file, String host, Pattern path, YmlCatalogService catalog) implements CatalogProvider {

  @Override
  public Mono<List<Listing>> find(final String query) {
    return LocalFeedReader.read(file, LocalFeedReader.MAX_BYTES)
        .map(xml -> catalog.select(xml, query, this::link));
  }

  private Optional<String> link(final String value) {
    try {
      final URI uri = URI.create(value);
      if ("https".equals(uri.getScheme()) && host.equalsIgnoreCase(uri.getRawAuthority())
          && path.matcher(uri.getRawPath()).matches()) {
        final String raw = uri.getRawPath();
        final String canonical = raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
        return Optional.of("https://" + host + canonical);
      }
    } catch (final IllegalArgumentException invalid) {
      return Optional.empty();
    }
    return Optional.empty();
  }
}
