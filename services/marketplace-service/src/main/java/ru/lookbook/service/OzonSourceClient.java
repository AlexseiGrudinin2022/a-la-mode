package ru.lookbook.service;

import tools.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

/** Ограничивает размер и время ответа. Не пересылает служебные заголовки поставщику. */
@Component
@RequiredArgsConstructor
class OzonSourceClient {
  private static final String LOCAL_FEED = "file:///run/ozon-feed/offers.yml";
  private static final String PROVIDER =
      "https://api.apify.com/v2/acts/hyperbach~ozon-scraper/run-sync-get-dataset-items?timeout=50";
  private static final int MAX_REDIRECTS = 2;
  private final OzonProperties settings;
  private final WebClient client;

  /** Следует только по ссылкам на тот же HTTPS-поиск. Ограничение времени общее для всей цепочки. */
  Mono<String> publicPage(final String query) {
    final URI uri = URI.create(Marketplace.OZON.searchUrl(query));
    return page(uri, OzonSourceClient::searchRedirect);
  }

  /** Открывает только заранее проверенную ссылку на товар, в отдельной HTTP-сессии. */
  Mono<String> productPage(final OzonProductLink product) {
    return page(product.address(), product::matches);
  }

  private Mono<String> page(final URI address, final Predicate<URI> allowed) {
    return Mono.defer(() -> fetch(address, MAX_REDIRECTS, new CookieManager(), allowed))
        .timeout(settings.getTimeout());
  }

  Mono<String> feed() {
    final String address = settings.getFeedUrl();
    if (LOCAL_FEED.equals(address)) {
      return LocalFeedReader.read(Path.of(URI.create(LOCAL_FEED)), LocalFeedReader.MAX_BYTES)
          .timeout(settings.getTimeout());
    }
    final URI uri = URI.create(address);
    if (!Set.of("https", "http").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
      return Mono.error(new IllegalArgumentException("Адрес выгрузки некорректен."));
    }
    return client.get().uri(uri)
        .retrieve()
        .onStatus(status -> !status.is2xxSuccessful(), ClientResponse::createException)
        .bodyToMono(String.class)
        .filter(body -> !body.isBlank())
        .switchIfEmpty(Mono.error(new IllegalStateException("Нет документа.")))
        .timeout(settings.getTimeout());
  }

  private Mono<String> fetch(
      final URI uri, final int hops, final CookieManager session, final Predicate<URI> allowed) {
    return client.get().uri(uri)
        .accept(MediaType.TEXT_HTML)
        .header(HttpHeaders.ACCEPT_LANGUAGE, "ru-RU,ru;q=0.9")
        .headers(headers -> sendCookies(headers, uri, session))
        .retrieve()
        .toEntity(String.class)
        .flatMap(response -> read(uri, response, hops, session, allowed));
  }

  /** Изолированный контейнер cookie живёт только в цепочке одного запроса. */
  private static void sendCookies(final HttpHeaders headers, final URI uri, final CookieManager session) {
    try {
      session.get(uri, Map.of()).forEach((key, values) -> headers.addAll(key, values));
    } catch (final IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private Mono<String> read(
      final URI origin,
      final ResponseEntity<String> response,
      final int hops,
      final CookieManager session,
      final Predicate<URI> allowed) {
    final var status = response.getStatusCode();
    final URI location = response.getHeaders().getLocation();
    if (hops > 0 && status.is3xxRedirection() && location != null) {
      final URI next = origin.resolve(location);
      if (allowed.test(next) && !next.equals(origin)) {
        try {
          final var cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
          if (cookies != null) {
            session.put(origin, Map.of(HttpHeaders.SET_COOKIE, cookies));
          }
        } catch (final IOException error) {
          return Mono.error(error);
        }
        return fetch(next, hops - 1, session, allowed);
      }
    }
    final String body = response.getBody();
    if (status.is2xxSuccessful() && body != null && !body.isBlank()) {
      return Mono.just(body);
    }
    return Mono.error(WebClientResponseException.create(
        status.value(), "Нет документа.", HttpHeaders.EMPTY, new byte[0], null));
  }

  static boolean searchRedirect(final URI target) {
    return "https".equals(target.getScheme())
        && "www.ozon.ru".equals(target.getRawAuthority())
        && "/search/".equals(target.getRawPath());
  }

  /** Только при явно заданном токене и отсутствии настроенной выгрузки. */
  Mono<JsonNode> apify(final String query) {
    return client.post().uri(PROVIDER)
        .headers(h -> h.setBearerAuth(settings.getApifyToken()))
        .bodyValue(Map.of("queries", List.of(query), "maxResults", 8, "maxItems", 8))
        .retrieve()
        .onStatus(status -> !status.is2xxSuccessful(), ClientResponse::createException)
        .bodyToMono(JsonNode.class)
        .filter(JsonNode::isArray)
        .switchIfEmpty(Mono.error(new IllegalStateException("Нет списка товаров.")))
        .timeout(settings.getApifyTimeout());
  }
}
