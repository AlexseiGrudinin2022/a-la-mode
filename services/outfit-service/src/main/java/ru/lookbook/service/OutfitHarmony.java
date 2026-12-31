package ru.lookbook.service;

import java.util.List;
import java.util.Set;
import lombok.experimental.UtilityClass;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Item;

/** Мягкие предпочтения для комплекта. Цвет и стиль не исключают единственную подходящую вещь. */
@UtilityClass
class OutfitHarmony {
  private static final Set<Color> NEUTRAL =
      Set.of(Color.WHITE, Color.BLACK, Color.GREY, Color.BEIGE);
  private static final Set<Color> EARTH =
      Set.of(Color.KHAKI, Color.BROWN, Color.BEIGE, Color.GREEN);
  private static final Set<Color> COOL = Set.of(Color.BLUE, Color.SKY, Color.PURPLE, Color.PINK);
  private static final Set<Color> WARM = Set.of(Color.RED, Color.ORANGE, Color.YELLOW);
  private static final Set<Style> EVERYDAY =
      Set.of(Style.CASUAL, Style.CLASSIC, Style.SPORT, Style.BOLD);
  private static final Set<Style> DRESSY = Set.of(Style.EVENING, Style.ROMANTIC, Style.CLASSIC);
  private static final int ECHO = 2, RELATED = 1, CONFLICT = -5, STYLE_CONFLICT = -4;

  /** Джинсовые оттенки сочетаются с хаки и коричневым. У ярких цветов важен повтор. */
  private int colors(final Color a, final Color b) {
    if (a == b) {
      return ECHO;
    }
    if (NEUTRAL.contains(a) || NEUTRAL.contains(b)) {
      return 0;
    }
    if (EARTH.contains(a) && EARTH.contains(b)
        || COOL.contains(a) && COOL.contains(b)
        || WARM.contains(a) && WARM.contains(b)
        || denim(a) && EARTH.contains(b)
        || denim(b) && EARTH.contains(a)) {
      return RELATED;
    }
    return CONFLICT;
  }

  private boolean denim(final Color color) {
    return color == Color.BLUE || color == Color.SKY;
  }

  private int styles(final Style a, final Style b) {
    if (a == b) {
      return ECHO;
    }
    if (a == Style.SPORT || b == Style.SPORT) {
      return a == Style.CASUAL || b == Style.CASUAL || a == Style.BOLD || b == Style.BOLD
          ? RELATED
          : STYLE_CONFLICT;
    }
    if (EVERYDAY.contains(a) && EVERYDAY.contains(b) || DRESSY.contains(a) && DRESSY.contains(b)) {
      return RELATED;
    }
    return 0;
  }

  /**
   * Средняя добавка на вещь, чтобы комплект из двух вещей не вытеснял платье только за счёт длины.
   */
  double score(final List<Item> items) {
    if (items.size() < 2) {
      return 0;
    }
    int total = 0;
    for (int i = 0; i < items.size(); i++) {
      final var a = items.get(i);
      for (int j = 0; j < i; j++) {
        final var b = items.get(j);
        total += colors(a.color(), b.color()) + styles(a.style(), b.style());
      }
    }
    return 2.0 * total / (items.size() * (items.size() - 1));
  }

  /** Выбирает нейтральное дополнение с учётом предпочтений события и уже выбранных оттенков. */
  boolean preferGrey(final List<Item> items, final List<Color> preferred) {
    if (preferred.contains(Color.GREY) != preferred.contains(Color.BEIGE)) {
      return preferred.contains(Color.GREY);
    }
    if (items.stream().anyMatch(i -> EARTH.contains(i.color()))) {
      return false;
    }
    return items.stream().anyMatch(i -> COOL.contains(i.color()) || i.color() == Color.GREY);
  }
}
