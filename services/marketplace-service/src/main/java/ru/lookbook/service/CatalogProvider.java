package ru.lookbook.service;

import java.util.List;
import java.util.Optional;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.CatalogPause;
import ru.lookbook.dto.Dto.Listing;

/** Контракт одного адаптера. Каждый источник отвечает за проверку ссылок и доступности своих товаров. */
interface CatalogProvider {
  Marketplace store();

  Mono<List<Listing>> find(String query);

  default Optional<CatalogPause> pause() {
    return Optional.empty();
  }
}
