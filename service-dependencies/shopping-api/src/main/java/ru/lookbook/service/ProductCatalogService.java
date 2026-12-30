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
  private record Entry(
      String id,
      String name,
      String match,
      String url,
      String details,
      String query,
      Integer minimum,
      Integer maximum) {}

  private final List<Dto.Offer> offers;
  private final Map<String, Entry> entriesByKey = new HashMap<>();
  private final Map<String, Pattern> patterns = new HashMap<>();

  ProductCatalogService(ObjectMapper json) throws IOException {
    var data = new ClassPathResource(RESOURCE).getContentAsByteArray();
    var entries = json.readValue(data, Entry[].class);
    offers = Arrays.stream(entries).map(e -> new Dto.Offer(e.id, e.name, e.url, true)).toList();
    for (var e : entries) {
      entriesByKey.put(e.id, e);
      patterns.put(e.id, Pattern.compile(e.match));
    }
  }

  /** Свойства исходного артикула не переносятся на замену из админки. */
  private Entry original(Dto.Offer offer) {
    var entry = entriesByKey.get(offer.id());
    return entry != null && entry.url.equals(offer.url()) && entry.name.equals(offer.name())
        ? entry
        : null;
  }

  String details(Dto.Offer offer) {
    var entry = original(offer);
    return entry == null || entry.details == null ? "" : entry.details;
  }

  String query(Dto.Offer offer) {
    var entry = original(offer);
    return entry == null || entry.query == null ? offer.name() : entry.query;
  }

  /** Границы продавца относятся к конкретной карточке, независимо от порогов сезонов. */
  boolean withinRange(Dto.Offer offer, Integer temperature) {
    var entry = original(offer);
    return temperature == null
        || entry == null
        || (entry.minimum == null || temperature >= entry.minimum)
            && (entry.maximum == null || temperature <= entry.maximum);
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
