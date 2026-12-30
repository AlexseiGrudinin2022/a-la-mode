package ru.lookbook.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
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
    String query = URLEncoder.encode(entry.name(), StandardCharsets.UTF_8);
    return new Dto.Product(key, entry.name(), entry.url(), OZON_SEARCH + query, reason);
  }

  /** Проверяет, есть ли похожая вещь в гардеробе. */
  boolean owned(String key, List<Dto.Item> items) {
    var pattern = catalog.pattern(key);
    return items.stream()
        .anyMatch(
            i ->
                pattern.matcher(i.name().toLowerCase(Locale.ROOT)).find()
                    || i.kind().name().equalsIgnoreCase(key));
  }
}
