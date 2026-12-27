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
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.OccasionService.Theme;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Подбирает сочетания вещей с ограничением числа промежуточных вариантов. */
@RequiredArgsConstructor
@Service
class OutfitSelectionService {
  private static final int PER_GROUP = 5, MAX_BASES = 48, STYLE_PRIORITY = 2, STYLE_WEIGHT = 4;
  private static final int BOLD_BLACK = 3,
      LAYERABLE = 2,
      KIND_MATCH = 2,
      ACCENT_PENALTY = 5;
  private static final Set<Color> NEUTRAL =
      Set.of(Color.WHITE, Color.BLACK, Color.GREY, Color.BEIGE);

  private final SeasonalStyleService climate;

  /** Оценивает вещь по стилю, предпочтениям и температуре. */
  private int score(Item item, Theme theme, Conditions weather) {
    int position = theme.styles().indexOf(item.style());
    int points = position < 0 ? 0 : (STYLE_PRIORITY - position) * STYLE_WEIGHT;
    if (item.favorite()) {
      points++;
    }
    if (theme.styles().contains(Style.BOLD) && item.color() == Color.BLACK) {
      points += BOLD_BLACK;
    }
    if (theme.outer() && item.kind() == Kind.TEE) {
      points += LAYERABLE;
    }
    if (item.kind().name().equalsIgnoreCase(theme.top())
        || item.kind().name().equalsIgnoreCase(theme.shoes())
        || item.kind().name().equalsIgnoreCase(theme.bottom())) {
      points += KIND_MATCH;
    }
    return points + climate.score(item, weather);
  }

  /** Суммирует оценки и снижает результат за конкурирующие цветовые акценты. */
  private int harmony(List<Item> items, Theme theme, Conditions weather) {
    long accents =
        items.stream().map(Item::color).distinct().filter(c -> !NEUTRAL.contains(c)).count();
    return items.stream().mapToInt(i -> score(i, theme, weather)).sum()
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
  List<Item> select(List<Item> all, Dto.Plan plan, Theme theme, Conditions weather) {
    var grouped =
        all.stream()
            .filter(i -> climate.suitable(i, weather))
            .sorted(Comparator.comparingInt((Item i) -> score(i, theme, weather)).reversed())
            .collect(Collectors.groupingBy(i -> i.kind().group));
    // Платье заменяет верх и низ. При неполном гардеробе предпочитаем готовую основу.
    var sets = new ArrayList<List<Item>>();
    if (!grouped.containsKey(Group.DRESS)
        || (grouped.containsKey(Group.UPPER) && grouped.containsKey(Group.LOWER))) {
      sets.add(List.of());
      expand(sets, top(grouped, Group.UPPER));
      expand(sets, top(grouped, Group.LOWER));
    }
    for (var dress : top(grouped, Group.DRESS)) {
      sets.add(List.of(dress));
    }
    expand(sets, top(grouped, Group.SHOES));
    Comparator<List<Item>> best =
        Comparator.comparingInt(
                (List<Item> outfit) -> harmony(outfit, theme, weather) / Math.max(1, outfit.size()))
            .reversed();
    sets.sort(best);
    // Ограничиваем число комбинаций до добавления верхней одежды и аксессуаров.
    sets = new ArrayList<>(sets.subList(0, Math.min(sets.size(), MAX_BASES)));
    if (weather.layer(theme.outer())
        || (!weather.warm() && grouped.keySet().equals(Set.of(Group.OUTER)))) {
      expand(sets, top(grouped, Group.OUTER));
    }
    expand(sets, top(grouped, Group.BAG));
    var details =
        top(grouped, Group.ACCESSORY).stream()
            .filter(
                i ->
                    i.kind() != Kind.GLASSES && i.kind() != Kind.HAT
                        || plan.occasion() == Occasion.WALK
                        || weather.cold() && i.kind() == Kind.HAT)
            .toList();
    if (!details.isEmpty()) {
      expand(sets, details);
    }
    sets.sort(best);

    return sets.get(plan.variant() % sets.size());
  }

  /** Оставляет лучшие вещи одной группы в порядке оценки. */
  private List<Item> top(Map<Group, List<Item>> grouped, Group group) {
    return grouped.getOrDefault(group, List.of()).stream().limit(PER_GROUP).toList();
  }
}
