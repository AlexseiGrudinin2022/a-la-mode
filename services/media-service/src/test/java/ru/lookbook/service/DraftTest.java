package ru.lookbook.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** Проверяет вытеснение записей при исчерпании ёмкости кэша черновиков. */
class DraftTest {
  @Test
  void replacingDraftKeepsOthersAndExpiresOldestOnInsert() {
    final var drafts = new DraftService();
    final var ids = Stream.generate(UUID::randomUUID).limit(DraftService.CAPACITY).toList();
    ids.forEach(id -> drafts.put(1, id, new byte[] {1}));
    drafts.put(1, ids.getLast(), new byte[] {2});
    assertArrayEquals(new byte[] {1}, drafts.draft(1, ids.getFirst()));
    drafts.put(1, UUID.randomUUID(), new byte[] {3});
    assertThrows(ResponseStatusException.class, () -> drafts.draft(1, ids.getFirst()));
    assertArrayEquals(new byte[] {2}, drafts.draft(1, ids.getLast()));
  }

  @Test
  void expiresAfterThirtyMinutesAndDoesNotLeakAcrossAccounts() {
    final var clock = org.mockito.Mockito.mock(java.time.Clock.class);
    final var now = java.time.Instant.EPOCH;
    org.mockito.Mockito.when(clock.instant()).thenReturn(now);
    final var drafts = new DraftService(clock);
    final var id = UUID.randomUUID();
    drafts.put(7, id, new byte[] {7});
    assertThrows(ResponseStatusException.class, () -> drafts.draft(8, id));
    org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(1800));
    assertThrows(ResponseStatusException.class, () -> drafts.draft(7, id));
  }
}
