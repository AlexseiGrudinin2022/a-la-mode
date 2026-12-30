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
  private static final Pattern LIGHT = Pattern.compile("летн|тонк|ажур|сетк|пляж|лёгк|легк");
  private static final Pattern WARM = Pattern.compile("шерст|зимн|пуховик|утепл|мехов|флис");
  private static final Pattern OTHER =
      Pattern.compile("выкройк|для кукол|для собак|для кошек|игрушк");
  private static final Pattern COLORS =
      Pattern.compile(
          "(?U)\\b(черн|сер[ыао]|син[ияе]|бел[ыао]|бежев|коричнев|красн|зел[её]н|розов|голуб|хаки|фиолетов)");
  private final ProductCatalogService catalog;

  List<Listing> candidates(final Offer offer, final Air air, final List<Listing> rows) {
    final Map<String, Listing> byUrl = new LinkedHashMap<>();
    final String color = color(offer.name() + " " + offer.keywords());
    for (final var item : rows) {
      final String name = item.name().toLowerCase(Locale.ROOT);
      if (catalog.pattern(offer.id()).matcher(name).find()
          && !OTHER.matcher(name).find()
          && compatible(air, name)
          && (color.isEmpty() || color(name).isEmpty() || color.equals(color(name)))
          && (offer.budget() == null || item.price() <= offer.budget())
          && (offer.minRating() == null
              || item.rating() != null && item.rating() >= offer.minRating())) {
        byUrl.putIfAbsent(item.url(), item);
      }
    }
    return byUrl.values().stream().limit(CANDIDATES).toList();
  }

  private static String color(final String text) {
    final var matcher = COLORS.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е'));
    return matcher.find() ? matcher.group().substring(0, 3) : "";
  }

  private static boolean compatible(final Air air, final String name) {
    if (air == Air.COLD && LIGHT.matcher(name).find() && !WARM.matcher(name).find()) {
      return false;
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
