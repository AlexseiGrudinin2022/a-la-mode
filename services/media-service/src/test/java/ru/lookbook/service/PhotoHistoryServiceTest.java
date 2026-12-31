package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Version;
import ru.lookbook.repository.PhotoHistoryRepository;
import ru.lookbook.repository.PhotoRepository;

/** Проверяет выбор версии на стороне БД и отказ до скачивания чужого файла. */
class PhotoHistoryServiceTest {
  private static final long OWNER = 19L;
  private static final UUID PHOTO = UUID.randomUUID();
  private static final String MIME = "image/png";
  private final PhotoHistoryRepository history = Mockito.mock(PhotoHistoryRepository.class);
  private final UserFileService files = Mockito.mock(UserFileService.class);
  private final PhotoHistoryService service =
      new PhotoHistoryService(Mockito.mock(PhotoRepository.class), history, files);

  @Test
  void latestUsesOneSnapshotWithoutListingHistory() {
    final var snapshot = new Version.Snapshot(
        "users/19/photo", PHOTO, OWNER, 7, MIME, "media", "checksum", 1);
    Mockito.when(history.findFirstByOwnerIdAndPhotoIdOrderByNumberDesc(OWNER, PHOTO))
        .thenReturn(Mono.just(snapshot));
    final byte[] data = {7};
    Mockito.when(files.read(OWNER, snapshot.file())).thenReturn(Mono.just(data));
    StepVerifier.create(service.image(OWNER, PHOTO, null))
        .expectNext(new Dto.Image(data, MIME))
        .verifyComplete();
    Mockito.verify(history).findFirstByOwnerIdAndPhotoIdOrderByNumberDesc(OWNER, PHOTO);
    Mockito.verifyNoMoreInteractions(history);
  }

  @Test
  void missingOrForeignVersionDoesNotReadObjectStorage() {
    Mockito.when(history.findByOwnerIdAndPhotoIdAndNumber(OWNER, PHOTO, 6)).thenReturn(Mono.empty());
    StepVerifier.create(service.image(OWNER, PHOTO, 6))
        .expectErrorSatisfies(error -> assertThat(error)
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND)))
        .verify();
    Mockito.verifyNoInteractions(files);
  }

  @Test
  void historyUsesOnlyNumbersAndDatesInRepositoryOrder() {
    final var first = Instant.EPOCH;
    final var second = first.plusSeconds(60);
    Mockito.when(history.versions(OWNER, PHOTO))
        .thenReturn(Flux.just(new Version.Summary(2, second), new Version.Summary(1, first)));
    StepVerifier.create(service.list(OWNER, PHOTO))
        .expectNext(new Dto.Revision(2, second, false), new Dto.Revision(1, first, false))
        .verifyComplete();
    Mockito.verifyNoInteractions(files);
  }
}
