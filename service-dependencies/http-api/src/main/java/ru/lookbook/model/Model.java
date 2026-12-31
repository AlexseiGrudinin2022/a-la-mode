package ru.lookbook.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ru.lookbook.config.Limits;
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

/** Формы запросов и ответов HTTP с ограничениями для входных данных. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Model {

  /** Открытые данные пользователя без пароля и его хеша. */
  public record Account(long id, String login, Role role, boolean primary) {}

  /** Логин и пароль для входа или создания учётной записи. */
  public record Credentials(
      @NotBlank @Size(max = Limits.LOGIN_MAX) String login,
      @NotBlank @Size(max = Limits.PASSWORD_INPUT_MAX) String password) {}

  /** Состояние входа, токен CSRF и доступность регистрации. */
  public record Session(Account account, String csrf, boolean registration) {}

  /** Назначаемая администратором роль. */
  public record Access(@NotNull Role role) {}

  /** Элемент справочника с идентификатором и подписью. */
  public record Option(String id, String label, String group) {}

  /** Категория гардероба и связанные с ней виды вещей. */
  public record Category(
      @Size(max = Limits.CATEGORY_KEY) String id,
      @NotBlank @Size(max = Limits.LABEL) String name,
      @NotNull CategoryIcon icon,
      @NotNull @Size(max = Limits.KINDS_PER_CATEGORY) List<@NotNull Kind> kinds) {}

  /** Пороги температуры и сезонные значения по умолчанию. */
  public record WeatherRules(
      @NotNull @Size(max = Limits.CITY) String city,
      Season season,
      @Min(Limits.TEMP_MIN) @Max(Limits.TEMP_MAX) Integer temperature,
      @NotNull Integer cold,
      @NotNull Integer cool,
      @NotNull Integer mild,
      @NotNull Integer warm,
      @NotNull Air winter,
      @NotNull Air spring,
      @NotNull Air summer,
      @NotNull Air autumn) {}

  /** Правила выбора вещей, рекомендаций и аудитории мероприятия. */
  public record EventRule(
      @Size(max = Limits.EVENT_KEY) String id,
      @NotBlank @Size(max = Limits.LABEL) String name,
      boolean enabled,
      @NotNull EventIcon icon,
      @NotNull List<@NotNull Style> styles,
      @NotNull List<@NotNull Color> colors,
      @NotNull List<@NotNull Group> required,
      @NotNull List<@NotNull Group> optional,
      @NotNull List<@NotNull Kind> accessories,
      boolean weather,
      boolean layer,
      @NotNull @Size(max = Limits.EVENT_TIP) String tip,
      @NotNull @Size(max = Limits.OFFER_COUNT) List<@NotBlank String> products,
      boolean automatic,
      @NotNull @Size(max = Limits.EVENT_USERS) List<@NotNull Long> users) {}

  /** Публичное представление без списка пользователей и внутренних правил. */
  public record EventOption(String id, String label, EventIcon icon, boolean weather) {}

  /** Критерии поиска без привязки к продавцу или артикулу. */
  public record Offer(
      @NotBlank @Size(max = Limits.OFFER_ID) String id,
      @NotBlank @Size(max = Limits.OFFER_NAME) String name,
      @Size(max = Limits.OFFER_NAME) String keywords,
      @Min(1) @Max(10000000) Integer budget,
      @DecimalMin("0") @DecimalMax("5") Double minRating,
      boolean enabled) {}

  /** Редакция общих справочников и правил приложения. */
  public record Settings(
      @NotNull Long revision,
      @NotNull @Size(max = Limits.CATEGORY_COUNT) List<@Valid @NotNull Category> categories,
      @NotNull @Valid WeatherRules weather,
      @NotEmpty @Size(max = Limits.EVENT_COUNT) List<@Valid @NotNull EventRule> events,
      @NotEmpty @Size(max = Limits.OFFER_COUNT) List<@Valid @NotNull Offer> offers,
      @Min(0) @Max(Limits.RECOMMENDATIONS) int limit,
      boolean registration) {}

  /** Действующие и исходные настройки для панели администратора. */
  public record Administration(Settings settings, Settings defaults, boolean yandexConfigured) {}

  /** Версия и состав категорий с признаком наследования. */
  public record Folders(
      @NotBlank @Size(max = Limits.FOLDER_VERSION) String version,
      boolean inherited,
      @NotNull @Size(max = Limits.CATEGORY_COUNT) List<@Valid @NotNull Category> categories) {}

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
      @Size(max = Limits.CATEGORY_KEY) String categoryId) {}

  /** Изменяемые свойства вещи и ссылка на временное изображение. */
  public record Edit(
      @NotBlank @Size(max = Limits.ITEM_NAME) String name,
      @NotNull Kind kind,
      @NotNull Color color,
      @NotNull Style style,
      boolean favorite,
      UUID draft,
      Presentation presentation,
      @Size(max = Limits.CATEGORY_KEY) String categoryId) {}

  /** Границы области для привязки правок к исходному снимку. */
  public record Projection(int x, int y, int width, int height) {}

  /** Черновик вещи с результатом распознавания для проверки перед сохранением. */
  public record Preview(UUID draft, String image, Kind kind, Color color, Projection projection) {}

  /** Выбранные пользователем вещи для совместного сохранения. */
  public record Batch(@NotEmpty @Size(max = Limits.BATCH_ITEMS) List<@NotNull @Valid Edit> items) {}

  /** Предложение покупки со ссылками и объяснением выбора. */
  public record Product(
      String id, String name, String search, String reason, String details, Style style, Air air) {}

  /** Проверенная выдача магазина на момент запроса. */
  public record Listing(String name, String url, int price, Double rating) {}

  /** Причина и срок ограничения доступа. Время указано в миллисекундах Unix. */
  public record CatalogPause(boolean verificationRequired, long retryAt) {}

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
      @Size(max = Limits.CITY) String city,
      @DecimalMin(Limits.MIN_LAT) @DecimalMax(Limits.MAX_LAT) Double latitude,
      @DecimalMin(Limits.MIN_LON) @DecimalMax(Limits.MAX_LON) Double longitude,
      @Min(Limits.MIN_OFFSET_MINUTES) @Max(Limits.MAX_OFFSET_MINUTES) Integer offset,
      boolean offline) {}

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
      @NotBlank @Size(max = Limits.EVENT_KEY) String occasion,
      boolean demo,
      @Min(0) @Max(Limits.VARIANT_MAX) int variant,
      Season season,
      @Min(Limits.TEMP_MIN) @Max(Limits.TEMP_MAX) Integer temperature) {}

  /** Позиция списка покупок с признаком приобретения. */
  public record Purchase(Long id, Product product, boolean bought) {}

  /** Изменение состояния товара в списке покупок. */
  public record Order(
      @NotBlank String product, boolean demo, boolean bought, Style style, Air air) {}

  /** Состав и условия образа для сохранения. */
  public record Save(
      @NotBlank @Size(max = Limits.EVENT_KEY) String occasion,
      boolean demo,
      @NotEmpty @Size(max = Limits.LOOK_ITEMS) List<@NotNull Long> items,
      Season season,
      @Min(Limits.TEMP_MIN) @Max(Limits.TEMP_MAX) Integer temperature) {}

  /** Выборка вещей и общее количество записей. */
  public record Page(List<Item> items, long total) {}

  /** Номер и время версии без закрытых адресов хранилища. */
  public record Revision(int number, java.time.Instant savedAt, boolean imported) {}
}
