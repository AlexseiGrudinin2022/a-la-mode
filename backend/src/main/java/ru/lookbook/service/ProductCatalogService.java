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

/** Читает поставляемый с приложением каталог покупок. */
@Service
class ProductCatalogService {
  private static final String RESOURCE = "products.json";

  /** Запись исходного каталога предложений. */
  private record Entry(String id, String name, String match, String url) {}

  private final List<Dto.Offer> offers;
  private final Map<String, Pattern> patterns = new HashMap<>();

  ProductCatalogService(ObjectMapper json) throws IOException {
    var data = new ClassPathResource(RESOURCE).getContentAsByteArray();
    var entries = json.readValue(data, Entry[].class);
    offers = Arrays.stream(entries).map(e -> new Dto.Offer(e.id, e.name, e.url, true)).toList();
    for (var e : entries) {
      patterns.put(e.id, Pattern.compile(e.match));
    }
  }

  /** Возвращает исходный список предложений для общих настроек. */
  List<Dto.Offer> defaults() {
    return offers;
  }

  /** Возвращает шаблон поиска аналогичной вещи по коду товара. */
  Pattern pattern(String key) {
    return patterns.get(key);
  }
}
