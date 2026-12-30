package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Dto.Listing;

/**
 * Читает открытую выдачу. Альтернативный поставщик включается только явной настройкой владельца.
 */
@Service("Ozon")
@Slf4j
class OzonMarketplace implements Marketplace {
  private static final String PROVIDER =
      "https://api.apify.com/v2/acts/hyperbach~ozon-scraper/run-sync-get-dataset-items?timeout=50";
  private final WebClient client =
      WebClient.builder().codecs(c -> c.defaultCodecs().maxInMemorySize(4 * 1024 * 1024)).build();
  private final OzonDecoder decoder;
  private final String token;

  OzonMarketplace(final OzonDecoder decoder, @Value("${market.apify-token:}") final String token) {
    this.decoder = decoder;
    this.token = token;
  }

  @Override
  public String name() {
    return "Ozon";
  }

  @Override
  public String searchUrl(final String query) {
    return ProductLinks.search(query);
  }

  @Override
  public Mono<List<Listing>> search(final String query) {
    final var source =
        token.isBlank()
            ? client
                .get()
                .uri(URI.create(searchUrl(query)))
                .retrieve()
                .onStatus(
                    org.springframework.http.HttpStatusCode::is3xxRedirection,
                    org.springframework.web.reactive.function.client.ClientResponse
                        ::createException)
                .bodyToMono(String.class)
                .publishOn(Schedulers.boundedElastic())
                .map(decoder::fromPage)
                .timeout(Duration.ofSeconds(5))
            : client
                .post()
                .uri(PROVIDER)
                .headers(h -> h.setBearerAuth(token))
                .bodyValue(Map.of("queries", List.of(query), "maxResults", 8, "maxItems", 8))
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(decoder::fromFeed)
                .timeout(Duration.ofSeconds(55));
    return source
        .doOnError(e -> log.warn("Ozon недоступен: {}", e.getClass().getSimpleName()))
        .defaultIfEmpty(List.of());
  }
}
