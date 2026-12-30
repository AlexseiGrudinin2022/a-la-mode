package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto;

/** Проверяет выбор источника и смену местного часа без сетевых запросов и ожидания. */
class HourlyWeatherTest {
  private static final LocationService.Point POINT =
      new LocationService.Point(28.61, 77.21, "Дели", ZoneOffset.ofHoursMinutes(5, 30));
  private static final Dto.City REQUEST = new Dto.City("Дели", null, null, null, false);

  private final Clock clock = Mockito.mock(Clock.class);
  private final YandexPageService page = Mockito.mock(YandexPageService.class);
  private final YandexApiService api = Mockito.mock(YandexApiService.class);
  private final OpenMeteoService backup = Mockito.mock(OpenMeteoService.class);
  private final ObservationService observations =
      new ObservationService(page, api, backup, clock, new WeatherSettings());
  private final LocationService locations = Mockito.mock(LocationService.class);
  private final ClimateNormalService normals = Mockito.mock(ClimateNormalService.class);
  private final WeatherService weather =
      new WeatherService(normals, locations, observations, clock);

  private void at(final String value) {
    final var instant = Instant.parse(value);
    Mockito.when(clock.instant()).thenReturn(instant);
    Mockito.when(clock.millis()).thenReturn(instant.toEpochMilli());
  }

  @Test
  void refreshesAtLocalMidnightAndChangesSeason() throws Exception {
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    Mockito.when(page.read(POINT.latitude(), POINT.longitude()))
        .thenReturn(Mono.just(9), Mono.just(11));
    at("2026-02-28T18:00:00Z");
    final var first = weather.current(REQUEST).block();
    assertThat(first.source()).isEqualTo("YANDEX_PAGE");
    assertThat(first.refreshInSeconds()).isEqualTo(1800);
    assertThat(first.season()).isEqualTo(Season.WINTER);
    assertThat(first.time()).isEqualTo("23:30");
    at("2026-02-28T18:29:59Z");
    final var cached = weather.current(REQUEST).block();
    assertThat(cached.temperature()).isEqualTo(9);
    assertThat(cached.refreshInSeconds()).isOne();
    at("2026-02-28T18:30:00Z");
    final var next = weather.current(REQUEST).block();
    assertThat(next.temperature()).isEqualTo(11);
    assertThat(next.date()).isEqualTo("2026-03-01");
    assertThat(next.time()).isEqualTo("00:00");
    assertThat(next.refreshInSeconds()).isEqualTo(3600);
    assertThat(next.season()).isEqualTo(Season.SPRING);
    Mockito.verify(page, Mockito.times(2)).read(POINT.latitude(), POINT.longitude());
  }

  @Test
  void prefersConfiguredApiIncludingZeroCelsius() throws Exception {
    at("2026-12-27T14:00:00Z");
    Mockito.when(api.configured()).thenReturn(true);
    Mockito.when(api.read(POINT.latitude(), POINT.longitude())).thenReturn(Mono.just(0));
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    final var result = weather.current(REQUEST).block();
    assertThat(result.source()).isEqualTo("YANDEX_API");
    assertThat(result.temperature()).isZero();
    Mockito.verifyNoInteractions(page);
  }

  @Test
  void failedReadUsesNormalAndRetriesAfterThirtySeconds() throws Exception {
    Mockito.when(page.read(POINT.latitude(), POINT.longitude()))
        .thenReturn(Mono.error(new IOException()))
        .thenReturn(Mono.just(12));
    Mockito.when(backup.read(POINT.latitude(), POINT.longitude())).thenReturn(Mono.empty());
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    Mockito.when(normals.estimate(Mockito.anyDouble(), Mockito.anyDouble(), Mockito.any()))
        .thenReturn(7);
    at("2026-10-12T10:00:00Z");
    final var fallback = weather.current(REQUEST).block();
    assertThat(fallback.source()).isEqualTo("NORMAL");
    assertThat(fallback.temperature()).isEqualTo(7);
    at("2026-10-12T10:00:29Z");
    assertThat(weather.current(REQUEST).block().source()).isEqualTo("NORMAL");
    at("2026-10-12T10:00:30Z");
    assertThat(weather.current(REQUEST).block().temperature()).isEqualTo(12);
  }

  @Test
  void offlineAndCatalogDoNotRequestYandex() {
    at("2026-07-14T20:00:00Z");
    final var offline = new Dto.City("Дели", null, null, null, true);
    Mockito.when(locations.locate(offline)).thenReturn(POINT);
    Mockito.when(locations.city("Дели")).thenReturn(POINT);
    assertThat(weather.current(offline).block()).isEqualTo(weather.normal("Дели"));
    assertThat(Seasons.fallbackCity("")).isEqualTo("Москва");
    assertThat(Seasons.fallbackCity("Дели")).isEqualTo("Дели");
    Mockito.verifyNoInteractions(api, page, backup);
  }
}
