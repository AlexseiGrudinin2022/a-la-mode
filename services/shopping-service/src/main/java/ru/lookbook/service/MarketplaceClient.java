package ru.lookbook.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.contract.shopping.model.CatalogPage;
import ru.contract.shopping.model.CatalogQuery;
import ru.lookbook.dto.Dto.CatalogResult;
import ru.lookbook.mapper.CatalogMapper;
import ru.platform.Peer;

/** Общий клиент каталогов. Данные владельца гардероба не покидают сервис покупок. */
@Service
@RequiredArgsConstructor
class MarketplaceClient {
  private final Peer peer;
  private final CatalogMapper mapper;

  Mono<CatalogResult> search(final Marketplace store, final String query) {
    final var request = new CatalogQuery().query(query).store(store.id);
    return peer.post("marketplace-service", "/internal/v1/marketplace/search", 0, request, CatalogPage.class)
        .map(mapper::dto);
  }
}
