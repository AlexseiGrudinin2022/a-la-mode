package ru.lookbook.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import ru.lookbook.dto.Dto.Listing;

/**
 * Граница доверия Ozon. Отбрасывает неизвестное наличие, посторонние домены и некорректные цены.
 */
@lombok.extern.slf4j.Slf4j
@Component
@RequiredArgsConstructor
class OzonDecoder {
  private static final Set<String> HOSTS = Set.of("www.ozon.ru", "ozon.ru");
  private static final Pattern PATH = Pattern.compile("/product/(?:[\\w-]+-)?([0-9]+)/?");
  private static final Pattern PRICE = Pattern.compile("([0-9][0-9\\p{Z}]*)₽");
  private static final Pattern STARS = Pattern.compile("\\b([0-5][.,]\\d)\\s*(?:★|\\d+\\s*отзыв)");
  private static final Pattern SOLD_OUT =
      Pattern.compile("нет в наличии|закончился|распродан|узнать о поступлении");
  private final ObjectMapper json;

  List<Listing> fromPage(final String html) {
    final var doc = Jsoup.parse(html);
    final var result = new ArrayList<Listing>();
    for (final var tag : doc.select("script[type=application/ld+json]")) {
      try {
        collect(json.readTree(tag.data()), result);
      } catch (final JsonProcessingException invalid) {
        // Некорректный блок разметки не отменяет остальные карточки.
        continue;
      }
    }
    for (final var card : doc.select("[data-index]:has(a[href*=/product/])")) {
      readTile(card, result);
    }
    return result;
  }

  private void readTile(final Element card, final List<Listing> result) {
    final var link = card.selectFirst("a[href*=/product/]");
    final var title = card.selectFirst("[itemprop=name], [class*=tsBody][class*=Medium], img[alt]");
    final String text = card.text().toLowerCase(Locale.ROOT);
    final var price = PRICE.matcher(text);
    if (link == null
        || title == null
        || !price.find()
        || SOLD_OUT.matcher(text).find()
        || !text.contains("в корзину")) {
      return;
    }
    final var stars = STARS.matcher(text);
    add(
        result,
        title.tagName().equals("img") ? title.attr("alt") : title.text(),
        link.attr("href"),
        price.group(1).replaceAll("\\p{Z}", ""),
        stars.find() ? stars.group(1) : "");
  }

  private void collect(final JsonNode node, final List<Listing> result) {
    if (node.isArray()) {
      node.forEach(n -> collect(n, result));
    } else if (node.isObject()) {
      for (final String key : List.of("@graph", "itemListElement", "item")) {
        if (node.has(key)) {
          collect(node.path(key), result);
        }
      }
      if ("Product".equals(node.path("@type").asText())) {
        final var offers = node.path("offers");
        if (offers.isArray()) {
          offers.forEach(offer -> schema(node, offer, result));
        } else {
          schema(node, offers, result);
        }
      }
    }
  }

  private void schema(final JsonNode product, final JsonNode offer, final List<Listing> result) {
    if ("RUB".equals(offer.path("priceCurrency").asText())
        && Set.of("https://schema.org/InStock", "http://schema.org/InStock", "InStock")
            .contains(offer.path("availability").asText())) {
      add(
          result,
          product.path("name").asText(),
          offer.path("url").asText(product.path("url").asText()),
          offer.path("price").asText(),
          product.path("aggregateRating").path("ratingValue").asText());
    }
  }

  /** Формат выдачи поставщика Ozon. Цена берётся без скидки по карте. */
  List<Listing> fromFeed(final JsonNode rows) {
    final var result = new ArrayList<Listing>();
    for (final var row : rows) {
      if ("ok".equals(row.path("status").asText())
          && row.path("isAvailable").asBoolean()
          && "RUB".equals(row.path("currency").asText())
          && row.path("unitsLeft").asInt(1) > 0) {
        add(
            result,
            row.path("title").asText(),
            row.path("url").asText(),
            row.path("priceWithoutCard").asText(),
            row.path("rating").asText());
      }
    }
    return result;
  }

  private void add(
      final List<Listing> result,
      final String title,
      final String href,
      final String price,
      final String stars) {
    try {
      final var uri = URI.create("https://www.ozon.ru/").resolve(href);
      final var match = PATH.matcher(uri.getRawPath() == null ? "" : uri.getRawPath());
      if (!"https".equals(uri.getScheme())
          || uri.getHost() == null
          || !HOSTS.contains(uri.getHost())
          || uri.getPort() != -1
          || uri.getRawUserInfo() != null
          || !match.matches()
          || title.isBlank()
          || title.length() > 300) {
        return;
      }
      final double cost = Double.parseDouble(price);
      final Double rating =
          stars.isBlank() || "null".equals(stars) ? null : Double.valueOf(stars.replace(',', '.'));
      if (cost > 0
          && cost <= Integer.MAX_VALUE
          && (rating == null || Double.isFinite(rating) && rating >= 0 && rating <= 5)) {
        result.add(
            new Listing(
                title.strip(),
                "https://www.ozon.ru/product/" + match.group(1) + "/",
                (int) Math.ceil(cost),
                rating));
      }
    } catch (final IllegalArgumentException ex) {
      log.debug("Пропущена некорректная запись Ozon.");
    }
  }
}
