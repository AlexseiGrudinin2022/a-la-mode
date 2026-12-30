package ru.lookbook.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto;

/** Формирует предложения Ozon. */
@RequiredArgsConstructor
@Service
public class ProductLinks {
  private static final String OZON_SEARCH = "https://www.ozon.ru/search/?text=";

  private final ProductCatalogService catalog;

  /** Составляет предложение с прямой и поисковой ссылками. */
  Dto.Product product(Dto.Settings rules, String key, String reason) {
    var entry = rules.offers().stream().filter(p -> p.id().equals(key)).findFirst().orElse(null);
    if (entry == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нет такого товара в каталоге.");
    }
    String query = URLEncoder.encode(catalog.query(entry), StandardCharsets.UTF_8);
    return new Dto.Product(
        key, entry.name(), entry.url(), OZON_SEARCH + query, reason, catalog.details(entry));
  }

  boolean hasDetails(Dto.Offer offer) {
    return !catalog.details(offer).isEmpty();
  }

  boolean withinRange(Dto.Offer offer, Integer temperature) {
    return catalog.withinRange(offer, temperature);
  }

  /** Утеплённые брюки не заменяют куртку, а кепка не заменяет зимнюю шапку. */
  boolean owned(String key, List<Dto.Item> items) {
    var pattern = catalog.pattern(key);
    return items.stream()
        .anyMatch(
            i ->
                switch (key) {
                  case "knit", "greyKnit" -> i.kind() == Kind.KNIT || i.kind() == Kind.HOODIE;
                  case "puffer", "midseason" ->
                      i.kind().group == Group.OUTER && i.kind() != Kind.BLAZER;
                  case "winterBoots", "boots" -> i.kind() == Kind.BOOTS;
                  case "beanie" -> i.kind() == Kind.HAT;
                  case "cap" ->
                      i.kind() == Kind.HAT
                          && pattern.matcher(i.name().toLowerCase(Locale.ROOT)).find();
                  default ->
                      i.kind().name().equalsIgnoreCase(key)
                          || pattern.matcher(i.name().toLowerCase(Locale.ROOT)).find();
                });
  }
}
