package ru.lookbook.service;

import java.util.Arrays;
import java.util.EnumMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Config;
import ru.lookbook.dto.Dto.Option;
import ru.lookbook.repository.GarmentRepository;

/** Формирует настройки гардероба для текущего пользователя. */
@RequiredArgsConstructor
@Service
public class CatalogConfigService {
  private final GarmentRepository garments;
  private final SettingsService settings;
  private final FolderService categories;
  private final WeatherService weatherProvider;
  private final OccasionService occasions;

  /** Собирает справочники, личные категории и погодные значения для открытия приложения. */
  @Transactional(readOnly = true)
  public Config config() {
    var rules = settings.current();
    var weather = rules.weather();
    var folders = new EnumMap<Kind, String>(Kind.class);
    var personal = categories.current(rules);
    personal.categories().forEach(c -> c.kinds().forEach(k -> folders.put(k, c.id())));
    return new Config(
        Arrays.stream(Kind.values())
            .map(k -> new Option(k.name(), k.label, folders.getOrDefault(k, "")))
            .toList(),
        Arrays.stream(Color.values()).map(c -> new Option(c.name(), c.label, c.hex)).toList(),
        Arrays.stream(Style.values()).map(s -> new Option(s.name(), s.label, null)).toList(),
        occasions.available(rules),
        garments.existsByOwnerIdAndDemo(CurrentUser.id(), false),
        weather.season() == null ? WeatherService.currentSeason() : weather.season(),
        personal.categories(),
        WeatherService.fallbackCity(weather.city()),
        weather.temperature(),
        rules.revision(),
        personal.version(),
        personal.inherited(),
        weatherProvider.normal(weather.city()));
  }
}
