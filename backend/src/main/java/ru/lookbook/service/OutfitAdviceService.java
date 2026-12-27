package ru.lookbook.service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Подбирает пояснения и предложения покупок к составленному образу. */
@RequiredArgsConstructor
@Service
class OutfitAdviceService {
  private final ShoppingService shopping;
  private final SeasonalStyleService climate;
  private final OccasionService occasions;

  /** Определяет недостающие вещи и формирует рекомендации с учётом погоды. */
  Dto.Look describe(
      Dto.Settings rules,
      Long id,
      Occasion event,
      List<Item> items,
      List<Item> all,
      Conditions weather) {
    var theme = occasions.theme(event);
    var groups = items.stream().map(i -> i.kind().group).collect(Collectors.toSet());
    var missing = new ArrayList<Dto.Product>();
    if (weather.cold()
        && items.stream().noneMatch(i -> i.kind() == Kind.COAT)
        && !shopping.owned("puffer", all)) {
      missing.add(
          shopping.product(rules, "puffer", "Для улицы пригодится утеплённый верхний слой."));
    }
    if (weather.cold()
        && groups.contains(Group.UPPER)
        && items.stream().noneMatch(i -> i.kind() == Kind.KNIT || i.kind() == Kind.HOODIE)
        && all.stream().noneMatch(i -> i.kind() == Kind.HOODIE || i.kind() == Kind.KNIT)) {
      missing.add(shopping.product(rules, "knit", "Поверх лёгкого верха можно надеть свитер."));
    }
    if (!groups.contains(Group.DRESS)) {
      if (!groups.contains(Group.UPPER)) {
        missing.add(
            shopping.product(
                rules,
                weather.cold()
                    ? "knit"
                    : weather.warm() && theme.top().equals("tee") ? "top" : theme.top(),
                "Для комплекта не хватает верха."));
      }
      if (!groups.contains(Group.LOWER)) {
        missing.add(
            shopping.product(rules, theme.bottom(), "Дополнит верх и завершит основу комплекта."));
      }
    }
    if (!groups.contains(Group.SHOES)) {
      missing.add(
          shopping.product(
              rules,
              weather.cold() ? "boots" : weather.warm() ? "sneakers" : theme.shoes(),
              "В комплекте пока нет обуви."));
    }
    if (!weather.cold() && weather.layer(theme.outer()) && !groups.contains(Group.OUTER)) {
      missing.add(shopping.product(rules, "jacket", "Дополнительный слой для прохладной погоды."));
    }
    if (!groups.contains(Group.BAG) && !shopping.owned("bag", all)) {
      missing.add(shopping.product(rules, "bag", "Для телефона, ключей и мелочей."));
    }
    if (!(weather.cold() && theme.detail().equals("cap")) && !shopping.owned(theme.detail(), all)) {
      missing.add(shopping.product(rules, theme.detail(), theme.accent()));
    }
    return new Dto.Look(
        id,
        event,
        weather.season() == null ? theme.tip() : climate.advice(weather) + " " + theme.tip(),
        items,
        missing.stream()
            .filter(
                p -> rules.offers().stream().anyMatch(o -> o.enabled() && o.id().equals(p.id())))
            .filter(p -> !shopping.owned(p.id(), all))
            .limit(rules.limit())
            .toList(),
        weather.season(),
        weather.temperature());
  }
}
