package ru.lookbook.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Подбирает сочетания вещей с ограничением числа промежуточных вариантов. */
@RequiredArgsConstructor
@Service
class OutfitSelectionService {
  private static final int PER_GROUP = 5, MAX_BASES = 48;
  private static final int FIRST_STYLE = 8, OTHER_STYLE = 5, COLOR_MATCH = 9, ACCENT_PENALTY = 5;
  private static final Set<Color> NEUTRAL =
      Set.of(Color.WHITE, Color.BLACK, Color.GREY, Color.BEIGE);

  private final SeasonalStyleService climate;

  /** Оценивает вещь по стилю, предпочтениям и температуре. */
  private int score(Item item, EventRule rule, Conditions weather) {
    int position = rule.styles().indexOf(item.style());
    int points = position < 0 ? 0 : position == 0 ? FIRST_STYLE : OTHER_STYLE;
    if (item.favorite()) {
      points++;
    }
    if (rule.colors().contains(item.color())) {
      points += COLOR_MATCH;
    }
    return rule.weather() ? points + climate.score(item, weather) : points;
  }

  /** Суммирует оценки и снижает результат за конкурирующие цветовые акценты. */
  private int harmony(List<Item> items, EventRule rule, Conditions weather) {
    long accents =
        items.stream().map(Item::color).distinct().filter(c -> !NEUTRAL.contains(c)).count();
    return items.stream().mapToInt(i -> score(i, rule, weather)).sum()
        - ACCENT_PENALTY * (int) Math.max(0, accents - 1);
  }

  /** Расширяет каждый комплект одним из вариантов следующей группы. */
  private void expand(List<List<Item>> sets, List<Item> options) {
    if (options.isEmpty()) {
      return;
    }
    var previous = List.copyOf(sets);
    sets.clear();
    for (var base : previous) {
      for (Item option : options) {
        var next = new ArrayList<>(base);
        next.add(option);
        sets.add(next);
      }
    }
  }

  /** Составляет подходящие комплекты и возвращает вариант по номеру. */
  List<Item> select(List<Item> all, Dto.Plan plan, EventRule rule, Conditions weather) {
    var grouped =
        all.stream()
            .filter(i -> OccasionService.accepts(rule, i))
            .filter(i -> !rule.weather() || climate.suitable(i, weather))
            .sorted(Comparator.comparingInt((Item i) -> score(i, rule, weather)).reversed())
            .collect(Collectors.groupingBy(i -> i.kind().group));
    // Платье заменяет верх и низ. При неполном гардеробе предпочитаем готовую основу.
    var sets = new ArrayList<List<Item>>();
    boolean separates =
        rule.required().contains(Group.UPPER) || rule.required().contains(Group.LOWER);
    boolean dress = rule.required().contains(Group.DRESS);
    if (!dress
        && (separates
            || !grouped.containsKey(Group.DRESS)
            || grouped.containsKey(Group.UPPER) && grouped.containsKey(Group.LOWER))) {
      sets.add(List.of());
      expand(sets, top(grouped, Group.UPPER));
      expand(sets, top(grouped, Group.LOWER));
    }
    if (!separates) {
      for (var item : top(grouped, Group.DRESS)) {
        sets.add(List.of(item));
      }
    }
    if (sets.isEmpty()) {
      sets.add(List.of());
    }
    expand(sets, top(grouped, Group.SHOES));
    Comparator<List<Item>> best =
        Comparator.comparingInt(
                (List<Item> outfit) -> harmony(outfit, rule, weather) / Math.max(1, outfit.size()))
            .reversed();
    sets.sort(best);
    // Ограничиваем число комбинаций до добавления верхней одежды и аксессуаров.
    sets = new ArrayList<>(sets.subList(0, Math.min(sets.size(), MAX_BASES)));
    if (!rule.weather()
        || rule.required().contains(Group.OUTER)
        || weather.layer(rule.layer())
        || (!weather.warm() && grouped.keySet().equals(Set.of(Group.OUTER)))) {
      expand(sets, top(grouped, Group.OUTER));
    }
    expand(sets, top(grouped, Group.BAG));
    expand(sets, top(grouped, Group.ACCESSORY));
    sets.sort(best);

    return sets.get(plan.variant() % sets.size());
  }

  /** Оставляет лучшие вещи одной группы в порядке оценки. */
  private List<Item> top(Map<Group, List<Item>> grouped, Group group) {
    return grouped.getOrDefault(group, List.of()).stream().limit(PER_GROUP).toList();
  }
}
