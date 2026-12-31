package ru.lookbook.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.repository.PhotoHistoryRepository;
import ru.lookbook.repository.PhotoRepository;

/** Чтение истории и отзыв всех версий после удаления вещи. */
@Service
@RequiredArgsConstructor
public class PhotoHistoryService implements ru.platform.EventHandler {
  private final PhotoRepository photos;
  private final PhotoHistoryRepository history;
  private final UserFileService files;

  public Flux<Dto.Revision> list(final long owner, final UUID id) {
    return history.versions(owner, id)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)))
        .map(v -> new Dto.Revision(v.number(), v.savedAt(), false));
  }

  public Mono<Dto.Image> image(final long owner, final UUID id, final Integer number) {
    final var version = number == null
        ? history.findFirstByOwnerIdAndPhotoIdOrderByNumberDesc(owner, id)
        : history.findByOwnerIdAndPhotoIdAndNumber(owner, id, number);
    return version
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)))
        .flatMap(
            v -> files.read(owner, v.file()).map(bytes -> new Dto.Image(bytes, v.mediaType())));
  }

  @Override
  public Mono<Void> handle(final ru.platform.Event event) {
    return photos.deleteByOwnerIdAndId(event.ownerId(), event.payload().photoId());
  }
}
