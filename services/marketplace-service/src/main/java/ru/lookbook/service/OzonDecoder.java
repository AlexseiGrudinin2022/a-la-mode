package ru.lookbook.service;

import tools.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import ru.lookbook.dto.Dto.Listing;

/** Преобразует данные Ozon и проверяет ссылки на его товары. */
@Component
class OzonDecoder {
  /** Формат выдачи поставщика Ozon. Цена берётся без скидки по карте. */
  List<Listing> fromFeed(final JsonNode rows) {
    final var result = new ArrayList<Listing>();
    for (final var row : rows) {
      if ("ok".equals(row.path("status").asString())
          && row.path("isAvailable").booleanValue()
          && ListingValidator.RUB.equals(row.path("currency").asString())
          && (!row.hasNonNull("unitsLeft")
              || ListingValidator.POSITIVE_COUNT.matcher(row.path("unitsLeft").asString()).matches())) {
        listing(
                row.path("title").asString(""),
                row.path("url").asString(""),
                row.path("priceWithoutCard").asString(""),
                row.path("rating").asString(""))
            .ifPresent(result::add);
      }
    }
    return result;
  }

  /** Проверяет поля всех источников и строит ссылку только из проверенного артикула. */
  Optional<Listing> listing(final String title, final String href, final String price, final String stars) {
    return ListingValidator.listing(title, link(href), price, stars);
  }

  static Optional<String> link(final String address) {
    return OzonProductLink.parse(address).map(OzonProductLink::canonical);
  }
}
