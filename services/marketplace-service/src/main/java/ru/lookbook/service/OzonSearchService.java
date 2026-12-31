package ru.lookbook.service;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Dto.CatalogPause;
import ru.lookbook.dto.Dto.Listing;

/** Выбирает единственный источник. Сбой бесплатного источника не запускает платный запрос. */
@Service
@RequiredArgsConstructor
class OzonSearchService implements CatalogProvider {
  private final OzonProperties settings;
  private final OzonSourceClient client;
  private final OzonDecoder decoder;
  private final YmlCatalogService feed;
  private final OzonPublicCatalog catalog;

  @Override
  public Marketplace store() {
    return Marketplace.OZON;
  }

  @Override
  public Optional<CatalogPause> pause() {
    return catalog.currentPause();
  }

  @Override
  public Mono<List<Listing>> find(final String query) {
    if (!settings.getFeedUrl().isBlank()) {
      return client.feed()
          .publishOn(Schedulers.boundedElastic())
          .map(body -> feed.select(body, query, OzonDecoder::link));
    }
    if (!settings.getApifyToken().isBlank()) {
      return client.apify(query)
          .publishOn(Schedulers.boundedElastic())
          .map(decoder::fromFeed);
    }
    return catalog.find(query);
  }
}
