package ru.lookbook.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import ru.lookbook.config.WeatherSettings;

/** Проверяет вытеснение записей при исчерпании ёмкости обоих кэшей. */
class CacheTest {
  @Test
  void existingObservationDoesNotEvictAnotherPoint() throws Exception {
    final var page = Mockito.mock(YandexPageService.class);
    Mockito.when(page.read(Mockito.anyDouble(), Mockito.anyDouble())).thenReturn(Mono.just(15));
    final var settings = new WeatherSettings();
    settings.setCacheEntries(8);
    final var observations =
        new ObservationService(
            page,
            Mockito.mock(YandexApiService.class),
            Mockito.mock(OpenMeteoService.class),
            java.time.Clock.systemUTC(),
            settings);
    for (int i = 0; i < settings.getCacheEntries(); i++) {
      assertEquals(15, observations.current(point(i)).block().temperature());
    }
    observations.current(point(1)).block();
    observations.current(point(0)).block();
    Mockito.verify(page, Mockito.times(1)).read(0, 0);
    observations.current(point(settings.getCacheEntries())).block();
    observations.current(point(0)).block();
    Mockito.verify(page, Mockito.times(2)).read(0, 0);
  }

  private LocationService.Point point(final int i) {
    return new LocationService.Point(0, i / 100.0, "", ZoneOffset.UTC);
  }
}
