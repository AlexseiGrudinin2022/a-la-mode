package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.shopping.api.OzonApi;
import ru.contract.shopping.model.CatalogPage;
import ru.contract.shopping.model.CatalogQuery;
import ru.lookbook.mapper.CatalogMapper;
import ru.lookbook.service.OzonSearchService;

/** Внутренний поиск по фразе, которую сформировал сервис покупок. */
@RestController
@RequiredArgsConstructor
public class OzonController implements OzonApi {
  private final OzonSearchService search;
  private final CatalogMapper mapper;

  @Override
  public Mono<CatalogPage> searchOzon(final Mono<CatalogQuery> request, final ServerWebExchange exchange) {
    return request.map(CatalogQuery::getQuery)
        .flatMap(search::find)
        .map(mapper::model)
        .map(CatalogPage::new);
  }
}
