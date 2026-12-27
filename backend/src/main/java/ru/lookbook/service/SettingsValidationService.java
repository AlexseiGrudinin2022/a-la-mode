package ru.lookbook.service;

import java.net.URI;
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
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Offer;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.dto.Dto.WeatherRules;

/** Проверяет непротиворечивость справочников и правил подбора. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SettingsValidationService {

  /** Нормализует отображаемое название и проверяет допустимость. */
  static String name(String value) {
    String cleaned = value.replaceAll("(?U)\\s+", " ").strip();
    check(
        !cleaned.isEmpty() && cleaned.codePoints().noneMatch(Character::isISOControl),
        "Укажите название.");
    return cleaned;
  }

  /** Отклоняет запрос с заданным пояснением при нарушении условия. */
  private static void check(boolean ok, String message) {
    if (!ok) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
  }

  /** Проверяет порядок температурных границ. */
  static WeatherRules weather(WeatherRules w) {
    check(
        w.cold() >= Limits.TEMP_MIN
            && w.cold() < w.cool()
            && w.cool() < w.mild()
            && w.mild() < w.warm()
            && w.warm() < Limits.TEMP_MAX,
        "Границы должны возрастать от %d до %+d °C."
            .formatted(Limits.TEMP_MIN, Limits.TEMP_MAX - 1));
    var city = w.city().strip();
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
  static List<Category> categories(List<Category> edits, List<Category> previous) {
    var known = new HashSet<String>();
    previous.forEach(c -> known.add(c.id()));
    Arrays.stream(Group.values()).forEach(g -> known.add(g.name()));
    var used = EnumSet.noneOf(Kind.class);
    var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    names.add("Все вещи");
    var result = new ArrayList<Category>();
    for (var c : edits) {
      String label = name(c.name());
      check(names.add(label), "Категория с таким названием уже есть.");
      String id = c.id();
      if (id == null) {
        id = UUID.randomUUID().toString();
      } else {
        check(known.remove(id), "Неизвестный или повторяющийся идентификатор категории.");
      }
      for (var kind : c.kinds()) {
        check(used.add(kind), "Тип «" + kind.label + "» уже назначен другой категории.");
      }
      result.add(new Category(id, label, c.icon(), c.kinds()));
    }
    return result;
  }

  /** Проверяет набор доступных мероприятий. */
  static List<EventRule> events(List<EventRule> edits) {
    var ids = EnumSet.allOf(Occasion.class);
    var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    var result = new ArrayList<EventRule>();
    for (var e : edits) {
      String label = name(e.name());
      check(
          ids.remove(e.id()) && names.add(label),
          "Названия и коды событий должны быть уникальными.");
      result.add(new EventRule(e.id(), label, e.enabled()));
    }
    check(
        ids.isEmpty() && edits.stream().anyMatch(EventRule::enabled),
        "Сохраните все события и включите хотя бы одно.");
    return result;
  }

  /** Проверяет идентификаторы и адреса рекомендуемых товаров. */
  static List<Offer> offers(List<Offer> edits, Settings defaults) {
    var ids = new HashSet<String>();
    defaults.offers().forEach(p -> ids.add(p.id()));
    var result = new ArrayList<Offer>();
    for (var p : edits) {
      check(ids.remove(p.id()), "Проверьте список товаров.");
      String link = p.url().strip();
      check(ozon(link), "Укажите ссылку на карточку товара вида https://www.ozon.ru/product/…");
      result.add(new Offer(p.id(), name(p.name()), link, p.enabled()));
    }
    check(ids.isEmpty(), "В списке отсутствуют товары.");
    return result;
  }

  /** Разрешает ссылки на карточки товаров Ozon. */
  static boolean ozon(String link) {
    try {
      var uri = URI.create(link);
      return "https".equals(uri.getScheme())
          && ("www.ozon.ru".equals(uri.getHost()) || "ozon.ru".equals(uri.getHost()))
          && uri.getPort() == -1
          && uri.getUserInfo() == null
          && uri.normalize().getPath().matches("/product/[^/]+/?");
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }
}
