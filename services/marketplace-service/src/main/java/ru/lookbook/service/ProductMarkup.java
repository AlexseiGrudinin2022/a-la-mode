package ru.lookbook.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
      } catch (final JsonProcessingException invalid) {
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
        final String href = productUrl(node.path("url").asText(""), node.path("sku").asText(""), page);
        final var offers = node.path("offers");
        if (offers.isArray()) {
          offers.forEach(offer -> readOffer(node, offer, href, items));
        } else if (offers.hasNonNull("availability")) {
          readOffer(node, offers, href, items);
        } else {
          remember(links, href);
        }
      } else if ("ListItem".equals(type.asText())) {
        remember(links, node.path("url").asText(node.path("item").asText("")));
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
        if (PRODUCT.contains(name.asText())) {
          return true;
        }
      }
      return false;
    }
    return PRODUCT.contains(type.asText());
  }

  private void readOffer(
      final JsonNode product, final JsonNode offer, final String href, final List<Listing> items) {
    if (ListingValidator.RUB.equals(offer.path("priceCurrency").asText())
        && STOCK.contains(offer.path("availability").asText())) {
      decoder.listing(
              product.path("name").asText(""),
              offer.path("url").asText(href),
              offer.path("price").asText(""),
              product.path("aggregateRating").path("ratingValue").asText(""))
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
    final String href = productUrl(field(product, "url"), field(product, "sku"), page);
    final var offers = product.select("[itemprop=offers]");
    if (offers.isEmpty()) {
      remember(links, href);
    }
    for (final var offer : offers) {
      if (ListingValidator.RUB.equals(field(offer, "priceCurrency")) && STOCK.contains(field(offer, "availability"))) {
        final String url = field(offer, "url");
        decoder.listing(field(product, "name"), url.isBlank() ? href : url,
                field(offer, "price"), field(product, "ratingValue"))
            .ifPresent(items::add);
      }
    }
  }

  private static String field(final Element scope, final String name) {
    final var element = scope.selectFirst("[itemprop=" + name + "]");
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

  private static String productUrl(final String href, final String sku, final String page) {
    if (!href.isBlank()) {
      return href;
    }
    return sku.isBlank() ? page : OzonProductLink.query(sku).map(OzonProductLink::canonical).orElse("");
  }

  private static void remember(final Map<String, OzonProductLink> links, final String href) {
    OzonProductLink.parse(href).ifPresent(link -> links.putIfAbsent(link.sku(), link));
  }
}
