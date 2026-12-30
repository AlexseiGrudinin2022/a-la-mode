package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.contract.shopping.model.CatalogPage;
import ru.contract.shopping.model.CatalogQuery;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.mapper.CatalogMapper;
import ru.platform.Peer;

/** Обращается к каталогу без данных о владельце гардероба. */
@Service("Ozon")
@RequiredArgsConstructor
class OzonMarketplace implements Marketplace {
  private final Peer peer;
  private final CatalogMapper mapper;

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
    return peer.post("ozon-service", "/internal/v1/ozon/search", 0, new CatalogQuery(query), CatalogPage.class)
        .map(CatalogPage::getItems)
        .map(mapper::dto)
        .defaultIfEmpty(List.of());
  }
}
