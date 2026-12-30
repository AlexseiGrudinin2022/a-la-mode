package ru.lookbook.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
  static final String RUB = "RUB";
  static final Pattern POSITIVE_COUNT = Pattern.compile("[1-9][0-9]*");
  private static final String PRODUCT_URL = "https://www.ozon.ru/product/";
  private static final int MAX_TITLE_LENGTH = 300;
  private static final Set<String> HOSTS = Set.of("www.ozon.ru", "ozon.ru");
  private static final Set<String> IN_STOCK =
      Set.of("https://schema.org/InStock", "http://schema.org/InStock", "InStock");
  private static final Pattern PATH = Pattern.compile("/product/(?:[\\w-]+-)?([1-9][0-9]*)/?");
  private static final Pattern PRICE = Pattern.compile("[0-9]{1,10}(?:\\.[0-9]{1,2})?");
  private static final String AMOUNT =
      "(?<![0-9.,])(-?[0-9]{1,10}(?:\\p{Z}[0-9]{3}){0,3}(?:[.,][0-9]{1,2})?)\\p{Z}*₽";
  private static final String CARD = "(?:(?:ozon|озон)\\s+)?карт(?:ой|е|ы)";
  private static final Pattern CARD_TERMS = Pattern.compile("(?U)\\b(?:с|по|без)\\s+" + CARD + "\\b");
  private static final Pattern TILE_PRICE = Pattern.compile(AMOUNT);
  private static final Pattern WITHOUT_CARD = Pattern.compile("(?U)" + AMOUNT + "\\s*без\\s+" + CARD + "\\b");
  private static final Pattern STARS =
      Pattern.compile("(?U)\\b([0-5][.,]\\d)\\s*(?:★|\\d[\\d\\s]*отзыв)");
  private static final Pattern REMAINING =
      Pattern.compile("(?U)\\b[1-9]\\d*\\s*(?:ед|шт)\\.?\\s+остал");
  private static final Pattern SOLD_OUT =
      Pattern.compile("нет в наличии|закончился|распродан|узнать о поступлении|\\b0\\s*(ед|шт)\\.?\\s+остал");
  private final ObjectMapper json;

  List<Listing> fromPage(final String html) {
    final var doc = Jsoup.parse(html);
    final var result = new ArrayList<Listing>();
    if (doc.title().toLowerCase(Locale.ROOT).matches(".*(нет соединения|доступ ограничен|captcha|вы не робот).*")) {
      throw new BlockedPage();
    }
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
    final var title = card.selectFirst("[itemprop=name], [class*=tsBody][class*=Medium]");
    final var label = title == null ? card.selectFirst("img[alt]") : title;
    card.select("del, s, strike").remove();
    final String text = card.text().toLowerCase(Locale.ROOT);
    final var price = (CARD_TERMS.matcher(text).find() ? WITHOUT_CARD : TILE_PRICE).matcher(text);
    if (link == null
        || label == null
        || !price.find()
        || SOLD_OUT.matcher(text).find()
        || !(text.contains("в корзину") || REMAINING.matcher(text).find())) {
      return;
    }
    final var stars = STARS.matcher(text);
    listing(
            label.tagName().equals("img") ? label.attr("alt") : label.text(),
            link.attr("href"),
            price.group(1).replaceAll("\\p{Z}", "").replace(',', '.'),
            stars.find() ? stars.group(1) : "")
        .ifPresent(result::add);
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
    if (RUB.equals(offer.path("priceCurrency").asText())
        && IN_STOCK.contains(offer.path("availability").asText())) {
      listing(
              product.path("name").asText(""),
              offer.path("url").asText(product.path("url").asText("")),
              offer.path("price").asText(""),
              product.path("aggregateRating").path("ratingValue").asText(""))
          .ifPresent(result::add);
    }
  }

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
      final var uri = URI.create(href);
      final var match = PATH.matcher(uri.getRawPath() == null ? "" : uri.getRawPath());
      if (!match.matches() || !(href.startsWith("/product/") || trustedHost(uri))) {
        return Optional.empty();
      }
      final double cost = Double.parseDouble(price);
      final Double rating = stars.isBlank() ? null : Double.valueOf(stars.replace(',', '.'));
      if (cost > 0
          && cost <= Integer.MAX_VALUE
          && (rating == null || Double.isFinite(rating) && rating >= 0 && rating <= 5)) {
        final String url = PRODUCT_URL + match.group(1) + "/";
        return Optional.of(new Listing(title.strip(), url, (int) Math.ceil(cost), rating));
      }
    } catch (final IllegalArgumentException ex) {
      log.debug("Пропущена некорректная запись Ozon.");
    }
    return Optional.empty();
  }

  private static boolean trustedHost(final URI uri) {
    return "https".equalsIgnoreCase(uri.getScheme())
        && uri.getRawAuthority() != null
        && HOSTS.contains(uri.getRawAuthority().toLowerCase(Locale.ROOT));
  }

  /** Страница ограничения доступа при формально успешном HTTP-ответе. */
  static final class BlockedPage extends IllegalStateException {
    private static final long serialVersionUID = 1L;
  }
}
