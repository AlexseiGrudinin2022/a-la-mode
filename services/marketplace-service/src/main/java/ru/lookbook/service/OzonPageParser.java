package ru.lookbook.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import ru.lookbook.dto.Dto.Listing;

/** Разбирает публичный HTML. Не выполняет JavaScript и не запрашивает сеть. */
@Component
@RequiredArgsConstructor
class OzonPageParser {
  private static final Pattern VERIFICATION = Pattern.compile("captcha|капча|вы не робот|проверка доступа");
  private static final Pattern BLOCKED =
      Pattern.compile("нет соединения|доступ ограничен");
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
  private final OzonDecoder decoder;
  private final ProductMarkup markup;

  /** Для страницы без готовых предложений сохраняет проверенные ссылки в порядке выдачи. */
  Page search(final String html) {
    final var doc = document(html);
    final var items = new ArrayList<Listing>();
    final var links = new LinkedHashMap<String, OzonProductLink>();
    markup.read(doc, "", items, links);
    for (final var card : doc.select("[data-index]:has(a[href*=/product/]), article:has(a[href*=/product/])")) {
      readTile(card, items, links);
    }
    return new Page(List.copyOf(items), List.copyOf(links.values()));
  }

  /** На странице товара не учитывает похожие товары, другие размеры и рекламные ссылки. */
  List<Listing> product(final String html, final OzonProductLink requested) {
    final var doc = document(html);
    final var identifiers = doc.select("link[rel=canonical][href], meta[property=og:url][content]");
    for (final var tag : identifiers) {
      final String href = tag.hasAttr("href") ? tag.attr("href") : tag.attr("content");
      if (!requested.canonical().equals(OzonProductLink.parse(href).map(OzonProductLink::canonical).orElse(""))) {
        return List.of();
      }
    }
    final var items = new ArrayList<Listing>();
    markup.read(doc, identifiers.isEmpty() ? "" : requested.canonical(), items, new LinkedHashMap<>());
    return items.stream().filter(item -> requested.canonical().equals(item.url())).limit(1).toList();
  }

  private static Document document(final String html) {
    final var doc = Jsoup.parse(html);
    final String heading = heading(doc);
    final boolean verification = VERIFICATION.matcher(heading).find();
    if (verification || BLOCKED.matcher(heading).find()) {
      throw new BlockedPage(verification);
    }
    return doc;
  }

  private void readTile(
      final Element card, final List<Listing> result, final Map<String, OzonProductLink> links) {
    final var products = card.select("a[href*=/product/]").stream()
        .map(link -> OzonProductLink.parse(link.attr("href")))
        .flatMap(java.util.Optional::stream)
        .toList();
    if (products.isEmpty() || products.stream().anyMatch(link -> !link.sku().equals(products.getFirst().sku()))) {
      return;
    }
    final var link = products.getFirst();
    final var title = card.selectFirst("[itemprop=name], [class*=tsBody][class*=Medium]");
    final var label = title == null ? card.selectFirst("img[alt]") : title;
    card.select("del, s, strike").remove();
    final String text = card.text().toLowerCase(Locale.ROOT);
    final var price = (CARD_TERMS.matcher(text).find() ? WITHOUT_CARD : TILE_PRICE).matcher(text);
    if (SOLD_OUT.matcher(text).find()) {
      return;
    }
    if (label == null || !price.find() || !(text.contains("в корзину") || REMAINING.matcher(text).find())) {
      links.putIfAbsent(link.sku(), link);
      return;
    }
    final var stars = STARS.matcher(text);
    decoder.listing(
            label.tagName().equals("img") ? label.attr("alt") : label.text(),
            link.canonical(),
            price.group(1).replaceAll("\\p{Z}", "").replace(',', '.'),
            stars.find() ? stars.group(1) : "")
        .ifPresent(result::add);
  }

  /** Данные для обработки без дополнительных сетевых обращений и кандидаты на уточнение. */
  record Page(List<Listing> items, List<OzonProductLink> links) {}

  /** Для HTTP 403 достаточно заголовка страницы. Содержимое ответа в клиент не передаётся. */
  static boolean requiresVerification(final String html) {
    return VERIFICATION.matcher(heading(Jsoup.parse(html))).find();
  }

  private static String heading(final Document doc) {
    return (doc.title() + " " + doc.select("h1").text()).toLowerCase(Locale.ROOT);
  }

  /** Страница ограничения доступа при формально успешном HTTP-ответе. */
  static final class BlockedPage extends IllegalStateException {
    private static final long serialVersionUID = 1L;
    final boolean verification;

    BlockedPage(final boolean verification) {
      this.verification = verification;
    }
  }
}
