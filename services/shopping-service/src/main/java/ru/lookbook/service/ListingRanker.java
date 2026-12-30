package ru.lookbook.service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Dto.Listing;
import ru.lookbook.dto.Dto.Offer;

/** До сравнения по смыслу проверяет тип, сезон, цвет, лимит цены и минимальную оценку. */
@Service
@RequiredArgsConstructor
class ListingRanker {
  private static final int CANDIDATES = 24;
  private static final int RESULTS = 3;
  private static final double SEMANTIC = 0.75;
  private static final double PRICE = 0.10;
  private static final double RATING = 0.15;
  private static final Pattern SUMMER = Pattern.compile("летн|пляж");
  private static final Pattern LIGHT = Pattern.compile("тонк|ажур|сетк|л[её]гк");
  private static final Pattern WARM = Pattern.compile("шерст|зимн|пуховик|утепл|мехов|флис|т[её]пл");
  private static final Pattern OTHER =
      Pattern.compile(
          "(?U)\\b(?:выкройк|игрушк|для (?:кукол|собак|кошек|кошк|животн)|"
              + "(?:шнурки|стельки|чехол|средство|крем|щ[её]тка|пряжа) для )");
  private static final Pattern COLORS =
      Pattern.compile(
          "(?U)\\b(черн|сер[ыао]|син[ияе]|бел[ыао]|бежев|коричнев|красн|зел[её]н|розов|голуб|хаки|фиолетов)");
  private final ProductCatalogService catalog;

  List<Listing> candidates(final Offer offer, final Air air, final List<Listing> rows) {
    final Map<String, Listing> byUrl = new LinkedHashMap<>();
    final var type = catalog.pattern(offer.id());
    final String expected = color(offer.name() + " " + offer.keywords());
    for (final var item : rows) {
      if (!withinLimits(offer, item)) {
        continue;
      }
      final String name = item.name().toLowerCase(Locale.ROOT);
      final String actual = color(name);
      if (type.matcher(name).find()
          && !OTHER.matcher(name).find()
          && compatible(air, name)
          && (expected.isEmpty() || actual.isEmpty() || expected.equals(actual))) {
        byUrl.putIfAbsent(item.url(), item);
        if (byUrl.size() == CANDIDATES) {
          break;
        }
      }
    }
    return List.copyOf(byUrl.values());
  }

  private static boolean withinLimits(final Offer offer, final Listing item) {
    final Double rating = item.rating();
    return item.price() > 0
        && (offer.budget() == null || item.price() <= offer.budget())
        && (rating == null || rating >= 0 && rating <= 5)
        && (offer.minRating() == null || rating != null && rating >= offer.minRating());
  }

  private static String color(final String text) {
    final var matcher = COLORS.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е'));
    return matcher.find() ? matcher.group().substring(0, 3) : "";
  }

  private static boolean compatible(final Air air, final String name) {
    if (air == Air.COLD) {
      return !SUMMER.matcher(name).find() && (!LIGHT.matcher(name).find() || WARM.matcher(name).find());
    }
    return air != Air.WARM && air != Air.HOT || !WARM.matcher(name).find();
  }

  /** Семантическое сходство доминирует, выгодная цена и отзывы разрешают близкие варианты. */
  List<Listing> rank(final List<Listing> rows, final List<Double> scores) {
    final int cheapest = rows.stream().mapToInt(Listing::price).min().orElse(0);
    return IntStream.range(0, rows.size())
        .boxed()
        .sorted(
            Comparator.<Integer>comparingDouble(
                    i -> score(rows.get(i), cheapest, scores.isEmpty() ? 0 : scores.get(i)))
                .reversed())
        .limit(RESULTS)
        .map(rows::get)
        .toList();
  }

  private static double score(final Listing item, final int cheapest, final double semantic) {
    return SEMANTIC * semantic
        + PRICE * cheapest / item.price()
        + RATING * (item.rating() == null ? 0 : item.rating() / 5);
  }
}
