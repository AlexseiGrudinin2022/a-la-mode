package ru.lookbook.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Dto.Listing;

/** Читает свежий прайс поставщика без передачи ему запросов пользователей. */
@Service
class YmlCatalogService {
  private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");
  private static final int MIN_WORD_LENGTH = 3;
  private static final int PREFIX_LENGTH = 5;
  private static final Pattern WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
  private static final Pattern OFFSET = Pattern.compile(".*(Z|[+-]\\d\\d:\\d\\d)$");
  private final Duration maxAge;
  private final Clock clock;

  YmlCatalogService(@Value("${market.feed-max-age:1h}") final Duration maxAge, final Clock clock) {
    this.maxAge = maxAge;
    this.clock = clock;
  }

  /** Для ранжирования оставляет позиции, совпавшие хотя бы с одним словом запроса. */
  List<Listing> select(
      final String xml, final String query, final Function<String, Optional<String>> link) {
    final var document = Jsoup.parse(xml, "", Parser.xmlParser());
    final var catalog = document.selectFirst("> yml_catalog[date]");
    if (catalog == null || !fresh(catalog.attr("date"))) {
      throw new IllegalArgumentException("Проверьте дату выгрузки.");
    }
    final var words = Arrays.stream(WORDS.split(normalize(query)))
        .filter(w -> w.length() >= MIN_WORD_LENGTH)
        .map(w -> w.substring(0, Math.min(PREFIX_LENGTH, w.length())))
        .distinct()
        .toList();
    final var matches = new ArrayList<Match>();
    for (final var offer : catalog.select("> shop > offers > offer[available=true]")) {
      final String name = title(offer);
      final long score = relevance(words, name);
      if (score > 0 && availableInRubles(offer)) {
        ListingValidator.listing(
                name,
                link.apply(offer.select("> url").text()),
                offer.select("> price").text(),
                offer.select("> rating").text())
            .ifPresent(item -> matches.add(new Match(item, score)));
      }
    }
    return matches.stream()
        .sorted(Comparator.comparingLong(Match::score).reversed())
        .map(Match::listing)
        .toList();
  }

  private static boolean availableInRubles(final Element offer) {
    final var stock = offer.select("> count");
    return ListingValidator.RUB.equals(offer.select("> currencyId").text())
        && (stock.isEmpty() || ListingValidator.POSITIVE_COUNT.matcher(stock.text()).matches());
  }

  private boolean fresh(final String stamp) {
    final String iso = stamp.strip().replace(' ', 'T');
    final Instant time = OFFSET.matcher(iso).matches()
        ? OffsetDateTime.parse(iso).toInstant()
        : LocalDateTime.parse(iso).atZone(MOSCOW).toInstant();
    final var now = clock.instant();
    return !time.isAfter(now) && time.isAfter(now.minus(maxAge));
  }

  private static String title(final Element offer) {
    final String name = offer.select("> name").text();
    return name.isBlank() ? offer.select("> typePrefix, > vendor, > model").text() : name;
  }

  private static String normalize(final String text) {
    return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
  }

  private static long relevance(final List<String> words, final String name) {
    final String[] tokens = WORDS.split(normalize(name));
    return words.stream().filter(word -> Arrays.stream(tokens).anyMatch(token -> token.startsWith(word))).count();
  }

  /** Число совпадений определяет порядок перед ограничением размера ответа. */
  private record Match(Listing listing, long score) {}
}
