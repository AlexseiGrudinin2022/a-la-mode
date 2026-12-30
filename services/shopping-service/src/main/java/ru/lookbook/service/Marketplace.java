package ru.lookbook.service;

import java.util.List;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;

/** Порт магазина. Только доступные предложения с проверенными адресами и рублёвыми ценами. */
interface Marketplace {
  String name();

  String searchUrl(String query);

  Mono<List<Dto.Listing>> search(String query);
}
