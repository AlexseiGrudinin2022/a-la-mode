package ru.lookbook.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Объединяет советы администратора, недостающие группы одежды и рекомендации Ozon. */
@RequiredArgsConstructor
@Service
class OutfitAdviceService {
  private final ShoppingService shopping;
  private final SeasonalStyleService climate;

  /** Привязанные товары имеют приоритет. Аналоги в гардеробе и скрытые товары пропускаются. */
  Dto.Look describe(
      Dto.Settings rules,
      Long id,
      EventRule event,
      List<Item> items,
      List<Item> all,
      Conditions weather) {
    var products = new LinkedHashMap<String, String>();
    for (String key : event.products()) {
      products.put(key, "Рекомендация для этого события.");
    }
    if (event.automatic()) {
      automatic(products, event, items, all, weather);
    }
    var eligible =
        rules.offers().stream()
            .filter(Dto.Offer::enabled)
            .filter(
                offer ->
                    !event.weather()
                        || weather.season() == null
                        || climate.suitableName(offer.name(), weather))
            .map(Dto.Offer::id)
            .collect(Collectors.toSet());
    var suggestions =
        products.entrySet().stream()
            .filter(p -> eligible.contains(p.getKey()))
            .filter(p -> !shopping.owned(p.getKey(), all))
            .limit(rules.limit())
            .map(p -> shopping.product(rules, p.getKey(), p.getValue()))
            .toList();
    String tip =
        weather.season() == null
            ? event.tip()
            : (climate.advice(weather) + " " + event.tip()).strip();
    return new Dto.Look(
        id,
        event.id(),
        tip,
        items,
        suggestions,
        id == null ? OccasionService.missing(event, items) : List.of(),
        weather.season(),
        weather.temperature());
  }

  private void automatic(
      Map<String, String> products,
      EventRule rule,
      List<Item> items,
      List<Item> all,
      Conditions weather) {
    var groups = items.stream().map(i -> i.kind().group).collect(Collectors.toSet());
    if (weather.cold()
        && includes(rule, Group.OUTER)
        && items.stream().noneMatch(i -> i.kind() == Kind.COAT)) {
      products.putIfAbsent("puffer", "Для улицы пригодится утеплённый верхний слой.");
    }
    if (weather.cold()
        && groups.contains(Group.UPPER)
        && all.stream().noneMatch(i -> i.kind() == Kind.HOODIE || i.kind() == Kind.KNIT)) {
      products.putIfAbsent("knit", "Поверх лёгкого верха можно надеть свитер.");
    }
    if (!groups.contains(Group.DRESS) && !rule.required().contains(Group.DRESS)) {
      suggest(
          products,
          groups,
          rule,
          Group.UPPER,
          weather.cold() ? "knit" : "shirt",
          "Для комплекта не хватает верха.");
      suggest(products, groups, rule, Group.LOWER, "pants", "Дополнит верх комплекта.");
    }
    suggest(
        products,
        groups,
        rule,
        Group.SHOES,
        weather.cold() ? "boots" : "sneakers",
        "В комплекте пока нет обуви.");
    if (!weather.cold() && (rule.required().contains(Group.OUTER) || weather.layer(rule.layer()))) {
      suggest(products, groups, rule, Group.OUTER, "jacket", "Дополнительный верхний слой.");
    }
    suggest(products, groups, rule, Group.BAG, "bag", "Для телефона, ключей и мелочей.");
  }

  private static boolean includes(EventRule rule, Group group) {
    return rule.required().contains(group) || rule.optional().contains(group);
  }

  private static void suggest(
      Map<String, String> products,
      Set<Group> groups,
      EventRule rule,
      Group group,
      String product,
      String reason) {
    if (includes(rule, group) && !groups.contains(group)) {
      products.putIfAbsent(product, reason);
    }
  }
}
