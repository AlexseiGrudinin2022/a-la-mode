package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.shopping.api.MarketplaceApi;
import ru.contract.shopping.model.CatalogPage;
import ru.contract.shopping.model.CatalogQuery;
import ru.lookbook.mapper.CatalogMapper;
import ru.lookbook.service.MarketplaceService;

/** Внутренний поиск по фразе, которую сформировал сервис покупок. */
@RestController
@RequiredArgsConstructor
public class MarketplaceController implements MarketplaceApi {
  private final MarketplaceService search;
  private final CatalogMapper mapper;

  @Override
  public Mono<CatalogPage> searchMarketplace(final Mono<CatalogQuery> request, final ServerWebExchange exchange) {
    return request.flatMap(q -> search.find(q.getStore(), q.getQuery())).map(mapper::model);
  }
}
