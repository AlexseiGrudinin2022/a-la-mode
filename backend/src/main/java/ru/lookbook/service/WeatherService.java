package ru.lookbook.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto;

/** Определяет погоду и сезон по местной дате с переходом к климатической норме. */
@RequiredArgsConstructor
@Service
public class WeatherService {
  private static final String DEFAULT_CITY = "Москва";
  private static final int HALF_YEAR = 6;

  private final ClimateNormalService normals;
  private final LocationService locations;
  private final ObservationService observations;
  private final Clock clock;

  /** Показывает, настроен ли ключ погодного API. */
  boolean configured() {
    return observations.configured();
  }

  /** Проверяет наличие указанного города в локальном справочнике. */
  void validateCity(String city) {
    if (!city.isBlank()) {
      locations.city(city);
    }
  }

  /** Определяет сезон по дате сервера для северного полушария. */
  static Season currentSeason() {
    return season(LocalDate.now(), false);
  }

  /** Учитывает сдвиг сезонов между полушариями. */
  static Season season(LocalDate date, boolean south) {
    Month month = date.getMonth().plus(south ? HALF_YEAR : 0);
    return switch (month) {
      case DECEMBER, JANUARY, FEBRUARY -> Season.WINTER;
      case MARCH, APRIL, MAY -> Season.SPRING;
      case JUNE, JULY, AUGUST -> Season.SUMMER;
      case SEPTEMBER, OCTOBER, NOVEMBER -> Season.AUTUMN;
    };
  }

  /** Выбирает резервный город для подбора без координат. */
  static String fallbackCity(String city) {
    return city.isBlank() ? DEFAULT_CITY : city;
  }

  /** Получает норму для города без обращения к сети. */
  Dto.Weather normal(String city) {
    return result(locations.city(fallbackCity(city)), true);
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
    Season season = season(date, p.latitude() < 0);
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
