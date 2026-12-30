package ru.lookbook.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;

/** Формирует предложения Ozon. */
@RequiredArgsConstructor
@Service
public class ProductLinks {
  private static final String OZON_SEARCH = "https://www.ozon.ru/search/?text=";

  private final ProductCatalogService catalog;

  Dto.Offer offer(final Dto.Settings rules, final String key) {
    return rules.offers().stream()
        .filter(p -> p.id().equals(key))
        .findFirst()
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный тип покупки."));
  }

  static String search(final String query) {
    return OZON_SEARCH + URLEncoder.encode(query, StandardCharsets.UTF_8);
  }

  /**
   * В ссылке только общие свойства. Личные названия, координаты и фотографии остаются на сервере.
   */
  Dto.Product product(
      final Dto.Settings rules,
      final String key,
      final String reason,
      final Style style,
      final Air air) {
    final var entry = offer(rules, key);
    final String query = (entry.name() + " " + entry.keywords()).strip();
    return new Dto.Product(key, entry.name(), search(query), reason, entry.keywords(), style, air);
  }

  /** Утеплённые брюки не заменяют куртку, а кепка не заменяет зимнюю шапку. */
  boolean owned(final String key, final List<Dto.Item> items) {
    final var pattern = catalog.pattern(key);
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
