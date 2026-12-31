package ru.lookbook.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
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
  private static final int FIRST_STYLE = 11, OTHER_STYLE = 5, COLOR_MATCH = 9;

  private final SeasonalStyleService climate;

  /** Оценивает вещь по стилю, предпочтениям и температуре. */
  private int score(final Item item, final EventRule rule, final Conditions weather) {
    final int position = rule.styles().indexOf(item.style());
    int points = position < 0 ? 0 : position == 0 ? FIRST_STYLE : OTHER_STYLE;
    if (item.favorite()) {
      points++;
    }
    if (rule.colors().contains(item.color())) {
      points += COLOR_MATCH;
    }
    return rule.weather() ? points + climate.score(item, weather) : points;
  }

  /** Сохраняет дробную часть оценки, чтобы не потерять небольшую разницу между вариантами. */
  private double harmony(final List<Item> items, final EventRule rule, final Conditions weather) {
    return items.stream().mapToInt(i -> score(i, rule, weather)).average().orElse(0)
        + OutfitHarmony.score(items);
  }

  /** Расширяет каждый комплект одним из вариантов следующей группы. */
  private void expand(final List<List<Item>> sets, final List<Item> options) {
    if (options.isEmpty()) {
      return;
    }
    final var previous = List.copyOf(sets);
    sets.clear();
    for (final var base : previous) {
      for (final Item option : options) {
        final var next = new ArrayList<>(base);
        next.add(option);
        sets.add(next);
      }
    }
  }

  /** Составляет подходящие комплекты и возвращает вариант по номеру. */
  List<Item> select(
      final List<Item> all, final Dto.Plan plan, final EventRule rule, final Conditions weather) {
    final var grouped =
        all.stream()
            .filter(i -> OccasionService.accepts(rule, i))
            .filter(i -> !rule.weather() || climate.suitable(i, weather))
            .sorted(Comparator.comparingInt((Item i) -> score(i, rule, weather)).reversed())
            .collect(Collectors.groupingBy(i -> i.kind().group));
    // Платье заменяет верх и низ. При неполном гардеробе предпочитаем готовую основу.
    var sets = new ArrayList<List<Item>>();
    final boolean separates =
        rule.required().contains(Group.UPPER) || rule.required().contains(Group.LOWER);
    final boolean dress = rule.required().contains(Group.DRESS);
    if (!dress
        && (separates
            || !grouped.containsKey(Group.DRESS)
            || grouped.containsKey(Group.UPPER) && grouped.containsKey(Group.LOWER))) {
      sets.add(List.of());
      expand(sets, top(grouped, Group.UPPER));
      expand(sets, top(grouped, Group.LOWER));
    }
    if (!separates) {
      for (final var item : top(grouped, Group.DRESS)) {
        sets.add(List.of(item));
      }
    }
    if (sets.isEmpty()) {
      sets.add(List.of());
    }
    expand(sets, top(grouped, Group.SHOES));
    final Comparator<List<Item>> best =
        Comparator.comparingDouble((List<Item> outfit) -> harmony(outfit, rule, weather))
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
  private List<Item> top(final Map<Group, List<Item>> grouped, final Group group) {
    return grouped.getOrDefault(group, List.of()).stream().limit(PER_GROUP).toList();
  }
}
