package ru.lookbook.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** Проверяет вытеснение записей при исчерпании ёмкости обоих кэшей. */
class DraftTest {
  @Test
  void replacingDraftKeepsOthersAndExpiresOldestOnInsert() {
    var drafts = new DraftService();
    var ids = Stream.generate(UUID::randomUUID).limit(DraftService.CAPACITY).toList();
    ids.forEach(id -> drafts.put(1, id, new byte[] {1}));
    drafts.put(1, ids.getLast(), new byte[] {2});
    assertArrayEquals(new byte[] {1}, drafts.draft(1, ids.getFirst()));
    drafts.put(1, UUID.randomUUID(), new byte[] {3});
    assertThrows(ResponseStatusException.class, () -> drafts.draft(1, ids.getFirst()));
    assertArrayEquals(new byte[] {2}, drafts.draft(1, ids.getLast()));
  }
}
