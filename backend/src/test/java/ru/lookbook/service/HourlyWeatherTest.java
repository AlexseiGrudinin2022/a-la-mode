package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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
  private final ObservationService observations = new ObservationService(page, api, clock);
  private final LocationService locations = Mockito.mock(LocationService.class);
  private final ClimateNormalService normals = Mockito.mock(ClimateNormalService.class);
  private final WeatherService weather =
      new WeatherService(normals, locations, observations, clock);

  private void at(String value) {
    var instant = Instant.parse(value);
    Mockito.when(clock.instant()).thenReturn(instant);
    Mockito.when(clock.millis()).thenReturn(instant.toEpochMilli());
  }

  @AfterEach
  void close() {
    observations.close();
  }

  @Test
  void refreshesAtLocalMidnightAndChangesSeason() throws Exception {
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    Mockito.when(page.read(POINT.latitude(), POINT.longitude())).thenReturn(9, 11);
    at("2026-02-28T18:00:00Z");
    var first = weather.current(REQUEST);
    assertThat(first.source()).isEqualTo("YANDEX_PAGE");
    assertThat(first.refreshInSeconds()).isEqualTo(1800);
    assertThat(first.season()).isEqualTo(Season.WINTER);
    assertThat(first.time()).isEqualTo("23:30");
    at("2026-02-28T18:29:59Z");
    var cached = weather.current(REQUEST);
    assertThat(cached.temperature()).isEqualTo(9);
    assertThat(cached.refreshInSeconds()).isOne();
    at("2026-02-28T18:30:00Z");
    var next = weather.current(REQUEST);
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
    Mockito.when(api.read(POINT.latitude(), POINT.longitude())).thenReturn(0);
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    var result = weather.current(REQUEST);
    assertThat(result.source()).isEqualTo("YANDEX_API");
    assertThat(result.temperature()).isZero();
    Mockito.verifyNoInteractions(page);
  }

  @Test
  void failedReadUsesNormalAndRetriesAfterThirtySeconds() throws Exception {
    Mockito.when(page.read(POINT.latitude(), POINT.longitude()))
        .thenThrow(new IOException())
        .thenReturn(12);
    Mockito.when(locations.locate(REQUEST)).thenReturn(POINT);
    Mockito.when(normals.estimate(Mockito.anyDouble(), Mockito.anyDouble(), Mockito.any()))
        .thenReturn(7);
    at("2026-10-12T10:00:00Z");
    var fallback = weather.current(REQUEST);
    assertThat(fallback.source()).isEqualTo("NORMAL");
    assertThat(fallback.temperature()).isEqualTo(7);
    at("2026-10-12T10:00:29Z");
    assertThat(weather.current(REQUEST).source()).isEqualTo("NORMAL");
    at("2026-10-12T10:00:30Z");
    assertThat(weather.current(REQUEST).temperature()).isEqualTo(12);
  }

  @Test
  void offlineAndCatalogDoNotRequestYandex() {
    at("2026-07-14T20:00:00Z");
    var offline = new Dto.City("Дели", null, null, null, true);
    Mockito.when(locations.locate(offline)).thenReturn(POINT);
    Mockito.when(locations.city("Дели")).thenReturn(POINT);
    assertThat(weather.current(offline)).isEqualTo(weather.normal("Дели"));
    assertThat(WeatherService.fallbackCity("")).isEqualTo("Москва");
    assertThat(WeatherService.fallbackCity("Дели")).isEqualTo("Дели");
    Mockito.verifyNoInteractions(api, page);
  }
}
