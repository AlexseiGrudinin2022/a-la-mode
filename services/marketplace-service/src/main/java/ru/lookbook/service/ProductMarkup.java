package ru.lookbook.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import ru.lookbook.dto.Dto.Listing;

/** Читает открытые данные Schema.org в JSON-LD и HTML, не смешивая поля разных товаров. */
@Component
@RequiredArgsConstructor
class ProductMarkup {
  private static final Set<String> STOCK =
      Set.of("https://schema.org/InStock", "http://schema.org/InStock", "InStock");
  private static final Set<String> PRODUCT =
      Set.of("Product", "https://schema.org/Product", "http://schema.org/Product");
  private static final List<String> NESTED = List.of("@graph", "mainEntity", "itemListElement", "item");
  private final ObjectMapper json;
  private final OzonDecoder decoder;

  void read(
      final Document doc,
      final String page,
      final List<Listing> items,
      final Map<String, OzonProductLink> links) {
    for (final var tag : doc.select("script[type^=application/ld+json]")) {
      try {
        collect(json.readTree(tag.data()), page, items, links);
      } catch (final JacksonException invalid) {
        // Один повреждённый блок не отменяет остальные предложения.
        continue;
      }
    }
    final var products = doc.select("[itemscope][itemtype$=/Product]");
    for (final var element : products) {
      if (PRODUCT.contains(element.attr("itemtype"))) {
        readProduct(element, products.size() == 1 ? page : "", items, links);
      }
    }
    if (!page.isBlank() && doc.select("script[type^=application/ld+json]").isEmpty() && products.isEmpty()) {
      readMetadata(doc, page, items);
    }
  }

  /** Для страницы без Schema.org требуются явная доступность и рублёвая цена в метаданных. */
  private void readMetadata(final Document doc, final String page, final List<Listing> items) {
    final String availability = meta(doc, "product:availability");
    if ("product".equalsIgnoreCase(meta(doc, "og:type"))
        && "in stock".equalsIgnoreCase(availability)
        && ListingValidator.RUB.equals(meta(doc, "product:price:currency"))) {
      decoder.listing(meta(doc, "og:title"), page, meta(doc, "product:price:amount"), "")
          .ifPresent(items::add);
    }
  }

  private static String meta(final Document doc, final String property) {
    return doc.select("meta[property=" + property + "][content]").attr("content").strip();
  }

  private void collect(
      final JsonNode node,
      final String page,
      final List<Listing> items,
      final Map<String, OzonProductLink> links) {
    if (node.isArray()) {
      node.forEach(child -> collect(child, node.size() == 1 ? page : "", items, links));
    } else if (node.isObject()) {
      final JsonNode type = node.path("@type");
      if (isProduct(type)) {
        final var reference = new ProductRef(node.path("url").asString(""), node.path("sku").asString(""), page);
        final var offers = node.path("offers");
        if (offers.isArray()) {
          offers.forEach(offer -> readOffer(node, offer, reference, items));
        } else if (offers.hasNonNull("availability")) {
          readOffer(node, offers, reference, items);
        } else {
          remember(links, reference.resolve("", ""));
        }
      } else if ("ListItem".equals(type.asString())) {
        remember(links, OzonProductLink.parse(node.path("url").asString(node.path("item").asString(""))));
      }
      for (final String key : NESTED) {
        if (node.has(key)) {
          final boolean primary = "mainEntity".equals(key) || "@graph".equals(key);
          collect(node.path(key), primary ? page : "", items, links);
        }
      }
    }
  }

  private static boolean isProduct(final JsonNode type) {
    if (type.isArray()) {
      for (final var name : type) {
        if (PRODUCT.contains(name.asString())) {
          return true;
        }
      }
      return false;
    }
    return PRODUCT.contains(type.asString());
  }

  private void readOffer(
      final JsonNode product, final JsonNode offer, final ProductRef reference, final List<Listing> items) {
    if (ListingValidator.RUB.equals(offer.path("priceCurrency").asString())
        && STOCK.contains(offer.path("availability").asString())) {
      reference.resolve(offer.path("url").asString(""), offer.path("sku").asString(""))
          .flatMap(link -> decoder.listing(
              product.path("name").asString(""),
              link.canonical(),
              offer.path("price").asString(""),
              product.path("aggregateRating").path("ratingValue").asString("")))
          .ifPresent(items::add);
    }
  }

  private void readProduct(
      final Element product,
      final String page,
      final List<Listing> items,
      final Map<String, OzonProductLink> links) {
    if (product.select("[itemscope][itemtype$=/Product]").size() > 1) {
      return;
    }
    final var reference = new ProductRef(field(product, "url"), field(product, "sku"), page);
    final var offers = product.select("[itemprop=offers]");
    if (offers.isEmpty()) {
      remember(links, reference.resolve("", ""));
    }
    for (final var offer : offers) {
      if (ListingValidator.RUB.equals(field(offer, "priceCurrency")) && STOCK.contains(field(offer, "availability"))) {
        reference.resolve(field(offer, "url"), field(offer, "sku"))
            .flatMap(link -> decoder.listing(field(product, "name"), link.canonical(),
                field(offer, "price"), field(product, "ratingValue")))
            .ifPresent(items::add);
      }
    }
  }

  private static String field(final Element scope, final String name) {
    final var owner = scope.closest("[itemprop=offers]");
    final var element = scope.select("[itemprop=" + name + "]").stream()
        .filter(node -> node.closest("[itemprop=offers]") == owner)
        .findFirst()
        .orElse(null);
    if (element == null) {
      return "";
    }
    for (final String attr : List.of("content", "href", "value")) {
      if (element.hasAttr(attr)) {
        return element.attr(attr).strip();
      }
    }
    return element.text();
  }

  /** Ссылка страницы, товар и предложение могут иметь разные адреса, но только один артикул. */
  private record ProductRef(String url, String sku, String page) {
    Optional<OzonProductLink> resolve(final String offerUrl, final String offerSku) {
      final var links = Stream.of(url, offerUrl, page)
          .filter(value -> !value.isBlank())
          .map(OzonProductLink::parse)
          .toList();
      final var first = links.isEmpty() ? OzonProductLink.query(sku.isBlank() ? offerSku : sku) : links.getFirst();
      return first.filter(link -> (sku.isBlank() || link.sku().equals(sku))
          && (offerSku.isBlank() || link.sku().equals(offerSku))
          && links.stream().allMatch(other -> other.isPresent() && link.sku().equals(other.get().sku())));
    }
  }

  private static void remember(final Map<String, OzonProductLink> links, final Optional<OzonProductLink> product) {
    product.ifPresent(link -> links.putIfAbsent(link.sku(), link));
  }
}
