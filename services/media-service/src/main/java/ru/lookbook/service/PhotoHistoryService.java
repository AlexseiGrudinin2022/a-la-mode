package ru.lookbook.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Version;
import ru.lookbook.repository.PhotoRepository;

/** Чтение истории и отзыв всех версий после удаления вещи. */
@Service
@RequiredArgsConstructor
public class PhotoHistoryService implements ru.platform.EventHandler {
  private final PhotoRepository repository;
  private final UserFileService files;

  private Flux<Version> versions(long owner, UUID id) {
    return repository
        .versions(owner, id)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)));
  }

  public Mono<List<Dto.Revision>> list(long owner, UUID id) {
    return versions(owner, id)
        .map(v -> new Dto.Revision(v.number(), v.savedAt(), false))
        .collectList();
  }

  public Mono<Dto.Image> image(long owner, UUID id, Integer number) {
    return versions(owner, id)
        .filter(v -> number == null || v.number() == number)
        .next()
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)))
        .flatMap(
            v -> files.read(owner, v.file()).map(bytes -> new Dto.Image(bytes, v.mediaType())));
  }

  @Override
  public Mono<Void> handle(ru.platform.Event event) {
    return repository.remove(event.ownerId(), event.payload().photoId());
  }
}
