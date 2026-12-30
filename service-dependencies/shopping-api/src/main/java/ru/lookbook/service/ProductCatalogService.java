package ru.lookbook.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Dto;

/** Сопоставляет типы недостающих вещей с названиями из гардероба и поисковой выдачи. */
@Service
class ProductCatalogService {
  private static final String RESOURCE = "needs.json";

  /** Поисковый шаблон без ссылок и артикулов. */
  private record Entry(String id, String name, String match, String keywords) {}

  private final List<Dto.Offer> offers;
  private final Map<String, Pattern> patterns = new HashMap<>();

  ProductCatalogService(final ObjectMapper json) throws IOException {
    final var data = new ClassPathResource(RESOURCE).getContentAsByteArray();
    final var entries = json.readValue(data, Entry[].class);
    offers =
        Arrays.stream(entries)
            .map(e -> new Dto.Offer(e.id, e.name, e.keywords, null, null, true))
            .toList();
    for (final var e : entries) {
      patterns.put(e.id, Pattern.compile(e.match, Pattern.UNICODE_CHARACTER_CLASS));
    }
  }

  /** Возвращает исходный список предложений для общих настроек. */
  List<Dto.Offer> defaults() {
    return offers;
  }

  /** Возвращает шаблон поиска аналогичной вещи по коду товара. */
  Pattern pattern(final String key) {
    return patterns.get(key);
  }
}
