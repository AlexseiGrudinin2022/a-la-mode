package ru.lookbook.service;

import static ru.lookbook.service.SettingsValidationService.categories;
import static ru.lookbook.service.SettingsValidationService.offers;
import static ru.lookbook.service.SettingsValidationService.weather;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.SecurityConfig;
import ru.lookbook.dto.Catalog.CategoryIcon;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto.Administration;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.entity.AppSettings;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.SettingsRepository;

/** Управляет общей конфигурацией и начальным набором значений приложения. */
@Service
@Transactional(readOnly = true)
@Order(-3)
public class SettingsService implements ApplicationRunner {
  private static final int SETTINGS_ID = 1, DEFAULT_RECOMMENDATIONS = 3;

  private final SettingsRepository repository;
  private final GarmentRepository garments;
  private final ObjectMapper json;
  private final Settings defaults;
  private final OccasionService occasions;
  private final EventValidationService validation;
  private final WeatherService weatherProvider;

  public SettingsService(
      SettingsRepository repository,
      GarmentRepository garments,
      ObjectMapper json,
      ProductCatalogService products,
      OccasionService occasions,
      EventValidationService validation,
      WeatherService weatherProvider) {
    this.repository = repository;
    this.garments = garments;
    this.weatherProvider = weatherProvider;
    this.json = json;
    this.occasions = occasions;
    this.validation = validation;
    var categories =
        Arrays.stream(Group.values())
            .map(
                group ->
                    new Category(
                        group.name(),
                        group.label,
                        CategoryIcon.valueOf(group.name()),
                        Arrays.stream(Kind.values()).filter(k -> k.group == group).toList()))
            .toList();
    defaults =
        new Settings(
            0L,
            categories,
            SeasonalStyleService.DEFAULTS,
            occasions.defaults(),
            products.defaults(),
            DEFAULT_RECOMMENDATIONS,
            true);
  }

  /** При первой установке записывает настройки в БД, при обновлении дополняет прежние события. */
  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    var row = repository.forUpdate();
    var settings = read(row);
    if (row.getPayload() == null || settings.events().stream().anyMatch(e -> e.icon() == null)) {
      var events = settings.events().stream().map(occasions::upgrade).toList();
      write(
          row,
          new Settings(
              settings.revision(),
              settings.categories(),
              settings.weather(),
              events,
              settings.offers(),
              settings.limit(),
              settings.registration()));
    }
  }

  private void write(AppSettings row, Settings settings) {
    try {
      row.setPayload(json.writeValueAsString(settings));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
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
            validation.validate(edit.events(), old, defaults),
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
    write(row, next);
    repository.flush();
    return new Administration(read(row), defaults, weatherProvider.configured());
  }
}
