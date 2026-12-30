package ru.lookbook.service;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/**
 * Сначала закрывает пробелы в комплекте. Необязательные покупки уступают место одежде по погоде.
 */
@Service
@RequiredArgsConstructor
class OutfitPurchaseService {
  private final ProductLinks shopping;
  private final SeasonalStyleService climate;

  List<Dto.Product> suggest(
      final Dto.Settings rules,
      final EventRule event,
      final List<Item> items,
      final List<Item> all,
      final Conditions weather) {
    final var available =
        all.stream().filter(i -> !event.weather() || climate.suitable(i, weather)).toList();
    final var offers =
        rules.offers().stream()
            .filter(Dto.Offer::enabled)
            .filter(
                o ->
                    !event.weather()
                        || weather.season() == null
                        || climate.suitableName(o.name() + " " + o.keywords(), weather))
            .collect(Collectors.toMap(Dto.Offer::id, o -> o));
    final var candidates = new LinkedHashMap<String, String>();
    if (event.automatic()) {
      complete(candidates, offers.keySet(), event, items, weather);
    }
    for (final String id : event.products()) {
      candidates.putIfAbsent(id, "Дополнение для события «" + event.name() + "».");
    }
    if (event.automatic() && !weather.cold() && event.optional().contains(Group.BAG)) {
      candidates.putIfAbsent("bag", "Для телефона, ключей и мелочей.");
    }
    final var style =
        items.stream()
            .map(Item::style)
            .filter(event.styles()::contains)
            .findFirst()
            .orElseGet(() -> event.styles().isEmpty() ? Style.CASUAL : event.styles().getFirst());
    return candidates.entrySet().stream()
        .filter(p -> offers.containsKey(p.getKey()))
        .filter(p -> !shopping.owned(p.getKey(), available))
        .limit(rules.limit())
        .map(
            p ->
                shopping.product(
                    rules,
                    p.getKey(),
                    explain(offers.get(p.getKey()), items, p.getValue()),
                    style,
                    weather.season() == null ? null : weather.air()))
        .toList();
  }

  /** Объяснение относится к желаемой вещи, а не к обещаниям продавца. */
  private String explain(final Dto.Offer offer, final List<Item> items, final String reason) {
    if (offer.keywords() == null || offer.keywords().isBlank()) {
      return reason;
    }
    return switch (offer.id()) {
      case "knit" ->
          offer.keywords().contains("бежев")
                  && items.stream()
                      .anyMatch(i -> i.color() == Color.KHAKI && i.kind() == Kind.JACKET)
              ? "Бежевый сочетается с хаки. Свитер даст тёплый слой под курткой."
              : reason;
      case "greyKnit" ->
          items.stream().anyMatch(i -> i.color() == Color.BLUE || i.color() == Color.SKY)
              ? "Тёмно-серый свитер сочетается с синими и голубыми вещами."
              : reason;
      case "beanie" ->
          offer.keywords().contains("чёрн")
                  && items.stream()
                      .anyMatch(i -> i.kind().group == Group.SHOES && i.color() == Color.BLACK)
              ? "Согреет на прогулке и повторит цвет чёрной обуви."
              : reason;
      default -> reason;
    };
  }

  /** Группы и допустимые аксессуары остаются под управлением конструктора событий. */
  private void complete(
      final Map<String, String> candidates,
      final Set<String> enabled,
      final EventRule event,
      final List<Item> items,
      final Conditions weather) {
    final var missing = EnumSet.noneOf(Group.class);
    missing.addAll(event.required());
    missing.addAll(event.optional());
    items.forEach(item -> missing.remove(item.kind().group));
    final boolean separates =
        !event.required().contains(Group.DRESS)
            && items.stream().noneMatch(i -> i.kind() == Kind.DRESS);
    if (separates) {
      final boolean knit =
          items.stream().anyMatch(i -> i.kind() == Kind.KNIT || i.kind() == Kind.HOODIE);
      if (weather.cold() && !knit && includes(event, Group.UPPER)) {
        String key = OutfitHarmony.preferGrey(items, event.colors()) ? "greyKnit" : "knit";
        if (!enabled.contains(key)) {
          key = key.equals("knit") ? "greyKnit" : "knit";
        }
        candidates.put(
            key,
            missing.contains(Group.UPPER)
                ? "Добавит недостающий тёплый слой."
                : "Добавьте тёплый слой поверх лёгкого верха.");
      } else if (missing.contains(Group.UPPER)) {
        candidates.put("shirt", "Для комплекта не хватает верха.");
      }
      if (missing.contains(Group.LOWER)) {
        candidates.put("pants", "Для комплекта не хватает низа.");
      }
    }
    if (missing.contains(Group.OUTER)
        && (weather.layer(event.layer()) || event.required().contains(Group.OUTER))) {
      final String key =
          weather.cold()
              ? (weather.temperature() != null
                      && weather.temperature() >= 0
                      && enabled.contains("midseason")
                  ? "midseason"
                  : "puffer")
              : "jacket";
      candidates.put(key, "В комплекте нет подходящей верхней одежды.");
    }
    if (missing.contains(Group.SHOES)) {
      candidates.put(
          weather.cold() ? "winterBoots" : "sneakers", "В комплекте нет обуви на эту погоду.");
    }
    if (weather.cold()
        && includes(event, Group.ACCESSORY)
        && (event.accessories().isEmpty() || event.accessories().contains(Kind.HAT))) {
      candidates.put("beanie", "Для холодной погоды подойдёт тёплая шапка.");
    }
    if (missing.contains(Group.BAG) && event.required().contains(Group.BAG)) {
      candidates.put("bag", "Для этого события нужна сумка.");
    }
  }

  private static boolean includes(final EventRule event, final Group group) {
    return event.required().contains(group) || event.optional().contains(group);
  }
}
