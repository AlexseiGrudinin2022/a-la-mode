package ru.lookbook.service;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Dto.CatalogPause;
import ru.lookbook.dto.Dto.Listing;

/** Загружает публичные страницы последовательно. Разбор HTML не занимает сетевые потоки. */
@Service
@RequiredArgsConstructor
class OzonPublicCatalog {
  private static final int MAX_DETAILS = 3;
  private final OzonSourceClient client;
  private final OzonPageParser parser;
  private final OzonProperties settings;
  private final PublicSearchPause pause;

  Optional<CatalogPause> currentPause() {
    return pause.current();
  }

  /** Для точного артикула или адреса карточки поисковая выдача не требуется. */
  Mono<List<Listing>> find(final String query) {
    return OzonProductLink.query(query).map(this::details).orElseGet(() -> search(query));
  }

  private Mono<List<Listing>> search(final String query) {
    return client.publicPage(query)
        .publishOn(Schedulers.boundedElastic())
        .map(parser::search)
        .transform(pause::protect)
        .flatMap(this::resolve);
  }

  private Mono<List<Listing>> resolve(final OzonPageParser.Page page) {
    if (!page.items().isEmpty() || page.links().isEmpty()) {
      return Mono.just(page.items());
    }
    return Flux.fromIterable(page.links())
        .take(MAX_DETAILS)
        .concatMap(link -> details(link).delaySubscription(settings.getProductDelay()))
        .flatMapIterable(items -> items)
        .collectList();
  }

  private Mono<List<Listing>> details(final OzonProductLink link) {
    return client.productPage(link)
        .publishOn(Schedulers.boundedElastic())
        .map(html -> parser.product(html, link))
        .transform(pause::protect)
        .onErrorReturn(WebClientResponseException.NotFound.class, List.of())
        .onErrorReturn(WebClientResponseException.Gone.class, List.of());
  }
}
