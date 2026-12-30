package ru.lookbook.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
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
  public void validateCity(final String city) {
    if (!city.isBlank()) {
      locations.city(city);
    }
  }

  /** Получает норму для города без обращения к сети. */
  public Dto.Weather normal(final String city) {
    return result(locations.city(Seasons.fallbackCity(city)), null);
  }

  /** Определяет погоду по данным устройства или выбранному городу. */
  public Mono<Dto.Weather> current(final Dto.City request) {
    return Mono.fromCallable(() -> locations.locate(request))
        .flatMap(
            point -> {
              if (request.offline()) {
                return Mono.fromCallable(() -> result(point, null));
              }
              return observations
                  .current(point)
                  .publishOn(Schedulers.boundedElastic())
                  .map(live -> result(point, live));
            })
        .subscribeOn(Schedulers.boundedElastic());
  }

  /** Местное время и климатическая норма вычисляются заново даже при попадании в кэш. */
  private Dto.Weather result(final LocationService.Point p, final ObservationService.Sample live) {
    final var now = clock.instant().atZone(p.zone());
    final var nextHour = now.truncatedTo(ChronoUnit.HOURS).plusHours(1);
    final long refreshInSeconds = ChronoUnit.SECONDS.between(now.withNano(0), nextHour);
    final var date = now.toLocalDate();
    final int average = normals.estimate(p.latitude(), p.longitude(), date);
    final Season season = Seasons.season(date, p.latitude() < 0);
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
    final var time =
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
