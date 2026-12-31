package ru.lookbook.dto;

import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.CategoryIcon;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.EventIcon;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Catalog.Style;

/** Внутренние неизменяемые структуры для обмена данными между сервисами. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Dto {

  /** Открытые данные пользователя без пароля и его хеша. */
  public record Account(long id, String login, Role role, boolean primary) {}

  /** Логин и пароль для входа или создания учётной записи. */
  public record Credentials(String login, String password) {}

  /** Состояние входа, токен CSRF и доступность регистрации. */
  public record Session(Account account, String csrf, boolean registration) {}

  /** Элемент справочника с идентификатором и подписью. */
  public record Option(String id, String label, String group) {}

  /** Категория гардероба и связанные с ней виды вещей. */
  public record Category(String id, String name, CategoryIcon icon, List<Kind> kinds) {}

  /** Пороги температуры и сезонные значения по умолчанию. */
  public record WeatherRules(
      String city,
      Season season,
      Integer temperature,
      Integer cold,
      Integer cool,
      Integer mild,
      Integer warm,
      Air winter,
      Air spring,
      Air summer,
      Air autumn) {}

  /** Правила выбора вещей, рекомендаций и аудитории мероприятия. */
  public record EventRule(
      String id,
      String name,
      boolean enabled,
      EventIcon icon,
      List<Style> styles,
      List<Color> colors,
      List<Group> required,
      List<Group> optional,
      List<Kind> accessories,
      boolean weather,
      boolean layer,
      String tip,
      List<String> products,
      boolean automatic,
      List<Long> users) {}

  /** Публичное представление без списка пользователей и внутренних правил. */
  public record EventOption(String id, String label, EventIcon icon, boolean weather) {}

  /** Критерии поиска без привязки к продавцу или артикулу. */
  public record Offer(
      String id, String name, String keywords, Integer budget, Double minRating, boolean enabled) {}

  /** Редакция общих справочников и правил приложения. */
  public record Settings(
      Long revision,
      List<Category> categories,
      WeatherRules weather,
      List<EventRule> events,
      List<Offer> offers,
      int limit,
      boolean registration) {}

  /** Действующие и исходные настройки для панели администратора. */
  public record Administration(Settings settings, Settings defaults, boolean yandexConfigured) {}

  /** Версия и состав категорий с признаком наследования. */
  public record Folders(String version, boolean inherited, List<Category> categories) {}

  /** Результат проверки доступа к внешней сети. */
  public record Connection(boolean connected) {}

  /** Справочники и персональные настройки для открытия гардероба. */
  public record Config(
      List<Option> kinds,
      List<Option> colors,
      List<Option> styles,
      List<EventOption> occasions,
      boolean hasPersonal,
      Season season,
      List<Category> categories,
      String city,
      Integer temperature,
      long revision,
      String folderVersion,
      boolean inherited,
      Weather normal) {}

  /** Карточка вещи с идентификатором снимка и параметрами отображения. */
  public record Item(
      Long id,
      String name,
      Kind kind,
      Color color,
      Style style,
      boolean favorite,
      boolean demo,
      UUID photoId,
      Presentation presentation,
      String categoryId) {}

  /** Изменяемые свойства вещи и ссылка на временное изображение. */
  public record Edit(
      String name,
      Kind kind,
      Color color,
      Style style,
      boolean favorite,
      UUID draft,
      Presentation presentation,
      String categoryId) {
    public Edit(
        final String name,
        final Kind kind,
        final Color color,
        final Style style,
        final boolean favorite,
        final UUID draft) {
      this(name, kind, color, style, favorite, draft, null, null);
    }
  }

  /** Границы области для привязки правок к исходному снимку. */
  public record Projection(int x, int y, int width, int height) {}

  /** Черновик вещи с результатом распознавания для проверки перед сохранением. */
  public record Preview(UUID draft, String image, Kind kind, Color color, Projection projection) {}

  /** Байты изображения и тип содержимого HTTP. */
  public record Image(byte[] data, String mediaType) {}

  /** Предложение покупки со ссылками и объяснением выбора. */
  public record Product(
      String id, String name, String search, String reason, String details, Style style, Air air) {}

  /** Проверенная выдача магазина на момент запроса. */
  public record Listing(String name, String url, int price, Double rating) {}

  /** Причина и срок ограничения доступа. Время указано в миллисекундах Unix. */
  public record CatalogPause(boolean verificationRequired, long retryAt) {}

  /** Внутренний ответ каталога без пользовательских данных. */
  public record CatalogResult(List<Listing> items, CatalogPause pause) {}

  /** Результат сравнения предложений с резервным поиском. */
  public record Matches(
      String marketplace,
      String search,
      String query,
      boolean neural,
      String checkedAt,
      List<Listing> choices,
      List<String> stores,
      CatalogPause pause) {}

  /** Город или координаты устройства, смещение времени и признак работы без сети. */
  public record City(
      String city, Double latitude, Double longitude, Integer offset, boolean offline) {}

  /** Температура, климатическая норма, дата и источник данных. */
  public record Weather(
      String city,
      int temperature,
      Season season,
      String time,
      int average,
      String source,
      String date,
      long refreshInSeconds) {}

  /** Состав образа, условия и рекомендации покупок. */
  public record Look(
      Long id,
      String occasion,
      String tip,
      List<Item> items,
      List<Product> suggestions,
      List<String> missing,
      Season season,
      Integer temperature) {}

  /** Мероприятие, погодные условия и номер запрошенного варианта. */
  public record Plan(
      String occasion, boolean demo, int variant, Season season, Integer temperature) {
    public Plan(final String occasion, final boolean demo, final int variant) {
      this(occasion, demo, variant, null, null);
    }
  }

  /** Позиция списка покупок с признаком приобретения. */
  public record Purchase(Long id, Product product, boolean bought) {}

  /** Изменение состояния товара в списке покупок. */
  public record Order(String product, boolean demo, boolean bought, Style style, Air air) {}

  /** Состав и условия образа для сохранения. */
  public record Save(
      String occasion, boolean demo, List<Long> items, Season season, Integer temperature) {
    public Save(final String occasion, final boolean demo, final List<Long> items) {
      this(occasion, demo, items, null, null);
    }
  }

  /** Выборка вещей и общее количество записей. */
  public record Page(List<Item> items, long total) {}

  /** Номер и время версии без закрытых адресов хранилища. */
  public record Revision(int number, java.time.Instant savedAt, boolean imported) {}
}
