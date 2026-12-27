package ru.lookbook.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Dto;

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

  @Test
  void replacingDraftKeepsOthersAndExpiresOldestOnInsert() {
    var drafts = new DraftService();
    var owner = new Dto.Account(1L, "test", Role.VISITOR);
    var ids = Stream.generate(UUID::randomUUID).limit(DraftService.CAPACITY).toList();
    try {
      SecurityContextHolder.getContext()
          .setAuthentication(
              UsernamePasswordAuthenticationToken.authenticated(owner, null, List.of()));
      ids.forEach(id -> drafts.put(id, new byte[] {1}));
      drafts.put(ids.getLast(), new byte[] {2});
      assertArrayEquals(new byte[] {1}, drafts.draft(ids.getFirst()));
      drafts.put(UUID.randomUUID(), new byte[] {3});
      assertThrows(ResponseStatusException.class, () -> drafts.draft(ids.getFirst()));
      assertArrayEquals(new byte[] {2}, drafts.draft(ids.getLast()));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }
}
