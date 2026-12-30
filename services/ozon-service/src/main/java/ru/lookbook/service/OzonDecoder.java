package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ru.lookbook.dto.Dto.Listing;

/** Проверяет поля предложений из всех источников и приводит их к общей модели. */
@Slf4j
@Component
class OzonDecoder {
  static final String RUB = "RUB";
  static final Pattern POSITIVE_COUNT = Pattern.compile("[1-9][0-9]*");
  private static final int MAX_TITLE_LENGTH = 300;
  private static final Pattern PRICE = Pattern.compile("[0-9]{1,10}(?:\\.[0-9]{1,2})?");

  /** Формат выдачи поставщика Ozon. Цена берётся без скидки по карте. */
  List<Listing> fromFeed(final JsonNode rows) {
    final var result = new ArrayList<Listing>();
    for (final var row : rows) {
      if ("ok".equals(row.path("status").asText())
          && row.path("isAvailable").booleanValue()
          && RUB.equals(row.path("currency").asText())
          && (!row.hasNonNull("unitsLeft") || POSITIVE_COUNT.matcher(row.path("unitsLeft").asText()).matches())) {
        listing(
                row.path("title").asText(""),
                row.path("url").asText(""),
                row.path("priceWithoutCard").asText(""),
                row.path("rating").asText(""))
            .ifPresent(result::add);
      }
    }
    return result;
  }

  /** Проверяет поля всех источников и строит ссылку только из проверенного артикула. */
  Optional<Listing> listing(final String title, final String href, final String price, final String stars) {
    if (title.isBlank() || title.length() > MAX_TITLE_LENGTH || !PRICE.matcher(price).matches()) {
      return Optional.empty();
    }
    try {
      final var link = OzonProductLink.parse(href);
      if (link.isEmpty()) {
        return Optional.empty();
      }
      final double cost = Double.parseDouble(price);
      final Double rating = stars.isBlank() ? null : Double.valueOf(stars.replace(',', '.'));
      if (cost > 0
          && cost <= Integer.MAX_VALUE
          && (rating == null || Double.isFinite(rating) && rating >= 0 && rating <= 5)) {
        final String url = link.get().canonical();
        return Optional.of(new Listing(title.strip(), url, (int) Math.ceil(cost), rating));
      }
    } catch (final IllegalArgumentException ex) {
      log.debug("Пропущена некорректная запись Ozon.");
    }
    return Optional.empty();
  }
}
