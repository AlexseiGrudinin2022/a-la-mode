package ru.lookbook.service;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.publisher.PublisherProbe;
import ru.lookbook.entity.StoredFile;
import ru.lookbook.repository.FileRepository;
import ru.lookbook.repository.ObjectRepository;

/** Проверяет защиту от повторной привязки и удаление только в пределах полученной аренды. */
class UserFileServiceTest {
  private static final long OWNER = 19L;
  private static final String KEY = "users/19/image";
  private static final String BUCKET = "media";
  private static final Instant DEADLINE = Instant.parse("2026-01-01T10:00:00.123456Z");
  private static final StoredFile FILE = new StoredFile(OWNER, BUCKET, KEY, "checksum", 1, DEADLINE);
  private final FileRepository records = Mockito.mock(FileRepository.class);
  private final ObjectRepository objects = Mockito.mock(ObjectRepository.class);
  private final UserFileService files = new UserFileService(records, objects, BUCKET);

  @Test
  void retainChecksOriginalDeadlineAndRejectsRecordsAlreadyClaimedByCleanup() {
    Mockito.when(records.retain(OWNER, KEY, DEADLINE)).thenReturn(Mono.just(1L)).thenReturn(Mono.just(0L));
    StepVerifier.create(files.retain(OWNER, FILE)).verifyComplete();
    StepVerifier.create(files.retain(OWNER, FILE)).verifyError(IllegalStateException.class);
  }

  @Test
  void existingFilesRemainReadableWithoutReservation() {
    final byte[] data = {97};
    final var file = new StoredFile(OWNER, BUCKET, KEY,
        "ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb", data.length);
    Mockito.when(objects.read(BUCKET, KEY, data.length + 1)).thenReturn(Mono.just(data));
    StepVerifier.create(files.read(OWNER, file)).expectNext(data).verifyComplete();
    Mockito.verifyNoInteractions(records);
  }

  @Test
  void cleanupChecksExactLeaseAndKeepsRecordForRetryAfterStorageFailure() {
    final PublisherProbe<Void> forget = PublisherProbe.empty();
    Mockito.when(records.expired(Mockito.anyInt(), Mockito.anyLong())).thenReturn(Flux.just(FILE));
    Mockito.when(records.deleteByOwnerIdAndObjectKeyAndDeadline(OWNER, KEY, DEADLINE))
        .thenReturn(forget.mono());
    Mockito.when(objects.remove(BUCKET, KEY))
        .thenReturn(Mono.error(new IllegalStateException("Нет связи с MinIO")))
        .thenReturn(Mono.empty());

    StepVerifier.create(files.cleanup()).verifyComplete();
    forget.assertWasNotSubscribed();
    StepVerifier.create(files.cleanup()).verifyComplete();
    forget.assertWasSubscribed();
  }
}
