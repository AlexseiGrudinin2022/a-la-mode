package ru.lookbook.service;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.contract.media.model.Reservation;
import ru.lookbook.config.Limits;
import ru.lookbook.entity.Version;
import ru.lookbook.repository.PhotoRepository;
import ru.lookbook.repository.ReservationRepository;

/** Проверяет весь пакет до первого PUT. При потере ответа операция повторяется с прежним UUID. */
@Service
@RequiredArgsConstructor
public class ReservationService {
  private final PhotoRepository photos;
  private final ReservationRepository reservations;
  private final TransactionalOperator tx;
  private final DraftService drafts;
  private final UserFileService files;

  private record Input(UUID id, byte[] bytes, boolean demo) {}

  public Mono<UUID> reserve(final long owner, final Reservation request) {
    final UUID op = request.getOperation();
    return reservations
        .existsByOwnerIdAndOperation(owner, op)
        .flatMap(
            done -> {
              if (done) {
                return Mono.just(op);
              }
              return Mono.fromCallable(() -> validate(owner, request))
                  .subscribeOn(Schedulers.boundedElastic())
                  .flatMapMany(Flux::fromIterable)
                  .concatMap(
                      i -> {
                        final var mime = i.demo ? "image/png" : "image/jpeg";
                        return files
                            .write(owner, "photos/" + i.id, i.demo ? ".png" : ".jpg", mime, i.bytes)
                            .map(file -> new Version(i.id, mime, file));
                      })
                  .collectSortedList(Comparator.comparing(Version::photo))
                  .flatMap(versions -> commit(owner, op, versions))
                  .thenReturn(op);
            });
  }

  /**
   * Транзакция начинается после всех загрузок в MinIO. Повтор не добавляет дубликаты.
   * Фотографии отсортированы по UUID для одинакового порядка блокировок в пересекающихся пакетах.
   */
  private Mono<Void> commit(final long owner, final UUID op, final List<Version> versions) {
    return reservations.reserve(owner, op)
        .flatMap(
            count -> count == 0
                ? reservations.existsByOwnerIdAndOperation(owner, op)
                    .filter(Boolean::booleanValue)
                    .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.CONFLICT)))
                    .then()
                : Flux.fromIterable(versions).concatMap(v -> append(owner, op, v)).then())
        .as(tx::transactional);
  }

  private Mono<Void> append(final long owner, final UUID op, final Version version) {
    final var photo = version.photo();
    final var key = version.file().objectKey();
    return photos.register(owner, photo)
        .then(photos.lock(owner, photo))
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.CONFLICT)))
        .then(files.retain(owner, version.file()))
        .then(photos.append(photo, op, key, version.mediaType()));
  }

  private List<Input> validate(final long owner, final Reservation request)
      throws java.io.IOException {
    final var entries = request.getFiles();
    final var ids = new java.util.HashSet<UUID>();
    final var unique = new java.util.HashSet<UUID>();
    if (entries.isEmpty() || entries.size() > Limits.BATCH_ITEMS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    final var result = new java.util.ArrayList<Input>();
    for (final var entry : entries) {
      final Integer sample = entry.getSample();
      if (!ids.add(entry.getPhoto())
          || (sample == null && !unique.add(entry.getDraft()))
          || (sample != null && (sample < 1 || sample > 12 || entry.getDraft() != null))) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
      }
      final byte[] bytes =
          sample == null
              ? drafts.draft(owner, entry.getDraft())
              : new ClassPathResource("demo/%02d.png".formatted(sample)).getContentAsByteArray();
      result.add(new Input(entry.getPhoto(), bytes, sample != null));
    }
    return result;
  }
}
