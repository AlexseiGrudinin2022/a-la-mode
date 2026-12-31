package ru.lookbook.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.Offer;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.dto.Dto.WeatherRules;

/** Проверяет непротиворечивость справочников и правил подбора. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SettingsValidationService {

  /** Нормализует отображаемое название и проверяет допустимость. */
  static String name(final String value) {
    final String cleaned = value.replaceAll("(?U)\\s+", " ").strip();
    check(
        !cleaned.isEmpty() && cleaned.codePoints().noneMatch(Character::isISOControl),
        "Укажите название.");
    return cleaned;
  }

  /** Отклоняет запрос с заданным пояснением при нарушении условия. */
  static void check(final boolean ok, final String message) {
    if (!ok) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
  }

  /** Проверяет порядок температурных границ. */
  static WeatherRules weather(final WeatherRules w) {
    check(
        w.cold() >= Limits.TEMP_MIN
            && w.cold() < w.cool()
            && w.cool() < w.mild()
            && w.mild() < w.warm()
            && w.warm() < Limits.TEMP_MAX,
        "Границы должны возрастать от %d до %+d °C."
            .formatted(Limits.TEMP_MIN, Limits.TEMP_MAX - 1));
    final var city = w.city().strip();
    check(city.isEmpty() || city.length() >= 2, "Укажите город целиком.");
    check(
        city.isEmpty() || (w.temperature() == null && w.season() == null),
        "Выберите погоду по городу или ручные условия.");
    return new WeatherRules(
        city,
        w.season(),
        w.temperature(),
        w.cold(),
        w.cool(),
        w.mild(),
        w.warm(),
        w.winter(),
        w.spring(),
        w.summer(),
        w.autumn());
  }

  /** Проверяет названия, уникальность и состав категорий. */
  static List<Category> categories(final List<Category> edits, final List<Category> previous) {
    final var known = new HashSet<String>();
    previous.forEach(c -> known.add(c.id()));
    Arrays.stream(Group.values()).forEach(g -> known.add(g.name()));
    final var used = EnumSet.noneOf(Kind.class);
    final var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    names.add("Все вещи");
    final var result = new ArrayList<Category>();
    for (final var c : edits) {
      final String label = name(c.name());
      check(names.add(label), "Категория с таким названием уже есть.");
      final String id = c.id() == null ? UUID.randomUUID().toString() : c.id();
      if (c.id() != null) {
        check(known.remove(id), "Неизвестный или повторяющийся идентификатор категории.");
      }
      for (final var kind : c.kinds()) {
        check(used.add(kind), "Тип «" + kind.label + "» уже назначен другой категории.");
      }
      result.add(new Category(id, label, c.icon(), c.kinds()));
    }
    return List.copyOf(result);
  }

  /** Проверяет идентификаторы и дополнительные слова поисковых запросов. */
  static List<Offer> offers(final List<Offer> edits, final Settings defaults) {
    final var ids = new HashSet<String>();
    defaults.offers().forEach(p -> ids.add(p.id()));
    final var result = new ArrayList<Offer>();
    for (final var p : edits) {
      check(ids.remove(p.id()), "Проверьте список товаров.");
      final String keywords = p.keywords() == null ? "" : p.keywords().strip();
      check(
          !keywords.contains("://") && !p.name().contains("://"),
          "Укажите свойства вещи без ссылки.");
      result.add(
          new Offer(p.id(), name(p.name()), keywords, p.budget(), p.minRating(), p.enabled()));
    }
    check(ids.isEmpty(), "В списке отсутствуют критерии поиска.");
    return List.copyOf(result);
  }
}
