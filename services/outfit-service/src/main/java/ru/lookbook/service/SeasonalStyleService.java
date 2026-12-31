package ru.lookbook.service;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.dto.Dto.WeatherRules;

/** Учитывает температуру и использует сезонную оценку при отсутствии измерения. */
@Service
public class SeasonalStyleService {
  private static final List<String> INSULATED =
      List.of("утепл", "зимн", "пуховик", "парка", "тёпл", "тепл", "мехов");
  private static final List<String> LIGHT =
      List.of(
          "шелков",
          "шёлков",
          "соломен",
          "сандал",
          "босонож",
          "шлёп",
          "шлеп",
          "бомбер",
          "косух",
          "ветровк",
          "летн",
          "бейсболк",
          "кепк",
          "лёгк",
          "легк");
  private static final int SEASON_BONUS = 3, INSULATED_BONUS = 20;
  private static final int COLD_KNIT = 18, COOL_KNIT = 7, WARM_KNIT = -16;
  private static final int COLD_TEE = -10,
      WARM_TEE = 9,
      COLD_SKIRT = -9,
      WARM_SKIRT = 6,
      COLD_PANTS = 6;
  private static final int HOT_SHORTS = 8,
      WARM_SHOES = 8,
      COLD_COAT = 12,
      LIGHT_COAT = -4,
      COLD_ACCESSORY = 10,
      COOL_JACKET = 4;

  static final WeatherRules DEFAULTS =
      new WeatherRules("", null, null, 5, 14, 19, 25, Air.COLD, Air.COOL, Air.WARM, Air.COOL);

  /** Сезон и температурный диапазон для правил подбора. */
  record Conditions(Season season, Integer temperature, Air air) {
    /** Проверяет необходимость утепления. */
    boolean cold() {
      return air == Air.COLD;
    }

    /** Определяет условия для лёгкой одежды. */
    boolean warm() {
      return air == Air.HOT || air == Air.WARM;
    }

    /** Решает, нужен ли дополнительный слой для выбранного мероприятия. */
    boolean layer(final boolean occasionLayer) {
      return cold() || air == Air.COOL || air == Air.MILD && occasionLayer;
    }
  }

  /** Сопоставляет измеренную температуру или сезон с настроенными границами. */
  Conditions conditions(final Season requested, final Integer degrees, final WeatherRules rules) {
    final Integer temperature =
        requested == null && degrees == null ? rules.temperature() : degrees;
    final Season season =
        requested != null
            ? requested
            : rules.season() == null ? Seasons.currentSeason() : rules.season();
    final Air air;
    if (temperature == null) {
      air =
          switch (season) {
            case WINTER -> rules.winter();
            case SUMMER -> rules.summer();
            case AUTUMN -> rules.autumn();
            case SPRING -> rules.spring();
          };
    } else if (temperature <= rules.cold()) {
      air = Air.COLD;
    } else if (temperature <= rules.cool()) {
      air = Air.COOL;
    } else if (temperature <= rules.mild()) {
      air = Air.MILD;
    } else if (temperature <= rules.warm()) {
      air = Air.WARM;
    } else {
      air = Air.HOT;
    }
    return new Conditions(season, temperature, air);
  }

  /** Определяет признаки утеплённой вещи в её названии. */
  private static boolean insulated(final String name) {
    return INSULATED.stream().anyMatch(name::contains);
  }

  /** Учитывает явные признаки лёгких и утеплённых вещей в гардеробе и в каталоге магазина. */
  boolean suitableName(final String title, final Conditions c) {
    final String name = title.toLowerCase(Locale.ROOT);
    if (insulated(name)) {
      return !c.warm() && c.air != Air.MILD;
    }
    return !c.cold() || LIGHT.stream().noneMatch(name::contains);
  }

  /** Проверяет допустимость вещи при заданных условиях. */
  boolean suitable(final Item item, final Conditions c) {
    if (!suitableName(item.name(), c)) {
      return false;
    }
    return switch (item.kind()) {
      case SHORTS -> c.warm() || c.air == Air.MILD;
      case GLASSES -> !c.cold();
      case SHOES, SNEAKERS -> !c.cold() || insulated(item.name().toLowerCase(Locale.ROOT));
      case COAT -> c.cold() || c.air == Air.COOL;
      case HOODIE, KNIT, BOOTS -> c.air != Air.HOT;
      case BLAZER -> !c.cold() && !c.warm();
      case JACKET -> !c.warm();
      case SCARF -> c.air != Air.HOT;
      default -> true;
    };
  }

  /** Оценивает сезонность вещи и её пригодность по температуре. */
  int score(final Item item, final Conditions c) {
    final Kind kind = item.kind();
    final int seasonBonus =
        switch (c.season) {
          case WINTER ->
              kind == Kind.KNIT || kind == Kind.COAT || kind == Kind.SCARF ? SEASON_BONUS : 0;
          case SPRING ->
              kind == Kind.SHIRT || kind == Kind.SNEAKERS || kind == Kind.BLAZER ? SEASON_BONUS : 0;
          case SUMMER ->
              kind == Kind.TEE || kind == Kind.DRESS || kind == Kind.GLASSES ? SEASON_BONUS : 0;
          case AUTUMN ->
              kind == Kind.JACKET || kind == Kind.JEANS || kind == Kind.BOOTS ? SEASON_BONUS : 0;
        };
    int weight =
        switch (kind) {
          case HOODIE, KNIT, BOOTS ->
              c.cold() ? COLD_KNIT : c.air == Air.COOL ? COOL_KNIT : c.warm() ? WARM_KNIT : 0;
          case TOP, TEE -> c.cold() ? COLD_TEE : c.warm() ? WARM_TEE : 0;
          case PANTS, JEANS -> c.cold() ? COLD_PANTS : 0;
          case SKIRT, DRESS -> c.cold() ? COLD_SKIRT : c.warm() ? WARM_SKIRT : 0;
          case SHORTS -> c.air == Air.HOT ? HOT_SHORTS : 0;
          case SNEAKERS, SHOES -> c.warm() ? WARM_SHOES : 0;
          case COAT -> c.cold() ? COLD_COAT : LIGHT_COAT;
          case HAT, SCARF -> c.cold() ? COLD_ACCESSORY : 0;
          case JACKET -> c.air == Air.COOL ? COOL_JACKET : 0;
          default -> 0;
        };
    final String name = item.name().toLowerCase(Locale.ROOT);
    if (c.cold() && insulated(name)) {
      weight += INSULATED_BONUS;
    }
    return weight + seasonBonus;
  }

  /** Формирует совет о погоде для готового образа. */
  String advice(final Conditions c, final List<Item> items) {
    return switch (c.air) {
      case COLD -> {
        final boolean outer =
            items.stream().anyMatch(i -> i.kind().group == ru.lookbook.dto.Catalog.Group.OUTER);
        final boolean warmLayer =
            items.stream()
                .anyMatch(
                    i ->
                        i.kind() == Kind.KNIT || i.kind() == Kind.HOODIE || i.kind() == Kind.DRESS);
        if (!outer) {
          yield "На улице холодно. Добавьте тёплую верхнюю одежду.";
        }
        if (!warmLayer) {
          yield "В комплекте не хватает тёплого слоя. Проверьте, подходят ли верхняя одежда и обувь"
              + " для такой погоды.";
        }
        yield "Проверьте, достаточно ли утеплены верхняя одежда и обувь.";
      }
      case COOL -> "Возьмите верхний слой, который легко снять в помещении.";
      case MILD -> "На вечер пригодится лёгкий жакет или ветровка.";
      case WARM -> "Выбирайте лёгкие ткани и свободную посадку.";
      case HOT -> "Для жары подойдут свободные вещи из хлопка или льна и головной убор.";
    };
  }
}
