package ru.lookbook.service;

import static ru.lookbook.service.SettingsValidationService.categories;
import static ru.lookbook.service.SettingsValidationService.events;
import static ru.lookbook.service.SettingsValidationService.offers;
import static ru.lookbook.service.SettingsValidationService.weather;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.SecurityConfig;
import ru.lookbook.dto.Catalog.CategoryIcon;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Dto.Administration;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.entity.AppSettings;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.SettingsRepository;

/** Управляет общей конфигурацией и начальным набором значений приложения. */
@Service
@Transactional(readOnly = true)
public class SettingsService {
  private static final int SETTINGS_ID = 1, DEFAULT_RECOMMENDATIONS = 3;

  private final SettingsRepository repository;
  private final GarmentRepository garments;
  private final ObjectMapper json;
  private final Settings defaults;
  private final WeatherService weatherProvider;

  public SettingsService(
      SettingsRepository repository,
      GarmentRepository garments,
      ObjectMapper json,
      ProductCatalogService products,
      WeatherService weatherProvider) {
    this.repository = repository;
    this.garments = garments;
    this.weatherProvider = weatherProvider;
    this.json = json;
    var categories =
        Arrays.stream(Group.values())
            .map(
                group ->
                    new Category(
                        group.name(),
                        switch (group) {
                          case UPPER -> "Верх";
                          case LOWER -> "Низ";
                          case DRESS -> "Платья";
                          case OUTER -> "Верхняя одежда";
                          case SHOES -> "Обувь";
                          case BAG -> "Сумки";
                          case ACCESSORY -> "Аксессуары";
                        },
                        CategoryIcon.valueOf(group.name()),
                        Arrays.stream(Kind.values()).filter(k -> k.group == group).toList()))
            .toList();
    var events =
        Arrays.stream(Occasion.values()).map(o -> new EventRule(o, o.label, true)).toList();
    defaults =
        new Settings(
            0L,
            categories,
            SeasonalStyleService.DEFAULTS,
            events,
            products.defaults(),
            DEFAULT_RECOMMENDATIONS,
            true);
  }

  /** Читает сохранённые параметры с учётом исходных значений. */
  private Settings read(AppSettings row) {
    if (row.getPayload() == null) {
      return defaults;
    }
    try {
      var s = json.readValue(row.getPayload(), Settings.class);
      return new Settings(
          row.getRevision(),
          s.categories(),
          s.weather(),
          s.events(),
          s.offers(),
          s.limit(),
          s.registration());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Invalid stored settings", e);
    }
  }

  /** Возвращает текущую редакцию настроек. */
  public Settings current() {
    return read(repository.findById(SETTINGS_ID).orElseThrow());
  }

  /** Получает согласованную редакцию для назначения категории. */
  public Settings lockDefaults() {
    return read(repository.forAssignment());
  }

  /** Предоставляет администратору текущие параметры, образец и состояние ключа погоды. */
  @PreAuthorize(SecurityConfig.ADMIN_ONLY)
  public Administration administration() {
    return new Administration(current(), defaults, weatherProvider.configured());
  }

  /** Проверяет версию и применяет согласованные изменения общих настроек. */
  @PreAuthorize(SecurityConfig.ADMIN_ONLY)
  @Transactional
  public Administration change(Settings edit) {
    var row = repository.forUpdate();
    var old = read(row);
    if (!edit.revision().equals(old.revision())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "Другой администратор изменил настройки. Закройте меню и откройте его заново.");
    }
    var next =
        new Settings(
            old.revision(),
            categories(edit.categories(), old.categories()),
            weather(edit.weather()),
            events(edit.events()),
            offers(edit.offers(), defaults),
            edit.limit(),
            edit.registration());
    var deleted =
        old.categories().stream()
            .map(Category::id)
            .filter(id -> next.categories().stream().noneMatch(c -> id.equals(c.id())))
            .toList();
    weatherProvider.validateCity(next.weather().city());
    if (!deleted.isEmpty()) {
      garments.resetCategories(deleted);
    }
    try {
      row.setPayload(json.writeValueAsString(next));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
    repository.flush();
    return new Administration(read(row), defaults, weatherProvider.configured());
  }
}
