package ru.lookbook.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto;

/** Определяет погоду и сезон по местной дате с переходом к климатической норме. */
@RequiredArgsConstructor
@Service
public class WeatherService {

  private final ClimateNormalService normals;
  private final LocationService locations;
  private final ObservationService observations;
  private final Clock clock;

  /** Показывает, настроен ли ключ погодного API. */
  public boolean configured() {
    return observations.configured();
  }

  /** Проверяет наличие указанного города в локальном справочнике. */
  public void validateCity(String city) {
    if (!city.isBlank()) {
      locations.city(city);
    }
  }

  /** Получает норму для города без обращения к сети. */
  public Dto.Weather normal(String city) {
    return result(locations.city(Seasons.fallbackCity(city)), true);
  }

  /** Определяет погоду по данным устройства или выбранному городу. */
  public Dto.Weather current(Dto.City request) {
    return result(locations.locate(request), request.offline());
  }

  /** Объединяет наблюдение, местное время и среднюю температуру для даты. */
  private Dto.Weather result(LocationService.Point p, boolean offline) {
    var live = offline ? null : observations.current(p);
    var now = clock.instant().atZone(p.zone());
    var nextHour = now.truncatedTo(ChronoUnit.HOURS).plusHours(1);
    long refreshInSeconds = ChronoUnit.SECONDS.between(now.withNano(0), nextHour);
    var date = now.toLocalDate();
    int average = normals.estimate(p.latitude(), p.longitude(), date);
    Season season = Seasons.season(date, p.latitude() < 0);
    if (live == null || live.temperature() == null) {
      return new Dto.Weather(
          p.label(),
          average,
          season,
          "",
          average,
          ObservationService.NORMAL,
          date.toString(),
          refreshInSeconds);
    }
    var time =
        Instant.ofEpochMilli(live.at()).atZone(p.zone()).toLocalTime().withSecond(0).withNano(0);
    return new Dto.Weather(
        p.label(),
        live.temperature(),
        season,
        time.toString(),
        average,
        live.source(),
        date.toString(),
        refreshInSeconds);
  }
}
