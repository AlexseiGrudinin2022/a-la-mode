package ru.lookbook.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Проверяет вытеснение записей при исчерпании ёмкости обоих кэшей. */
class CacheTest {
  @Test
  void existingObservationDoesNotEvictAnotherPoint() throws Exception {
    var page = Mockito.mock(YandexPageService.class);
    Mockito.when(page.read(Mockito.anyDouble(), Mockito.anyDouble())).thenReturn(15);
    var observations =
        new ObservationService(
            page, Mockito.mock(YandexApiService.class), java.time.Clock.systemUTC());
    try {
      for (int i = 0; i < ObservationService.CAPACITY; i++) {
        assertEquals(15, observations.current(point(i)).temperature());
      }
      observations.current(point(1));
      observations.current(point(0));
      Mockito.verify(page, Mockito.times(1)).read(0, 0);
      observations.current(point(ObservationService.CAPACITY));
      observations.current(point(0));
      Mockito.verify(page, Mockito.times(2)).read(0, 0);
    } finally {
      observations.close();
    }
  }

  private LocationService.Point point(int i) {
    return new LocationService.Point(0, i / 100.0, "", ZoneOffset.UTC);
  }
}
