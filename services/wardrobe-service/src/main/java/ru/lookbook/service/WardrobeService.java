package ru.lookbook.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Garment;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.OperationRepository;
import ru.platform.Dispatcher;
import ru.platform.Event;
import ru.platform.Journal;

/** Жизненный цикл вещи. Удаление и сообщения обоим получателям образуют одну транзакцию. */
@Service
@RequiredArgsConstructor
public class WardrobeService {
  private final GarmentRepository garments;
  private final DemoService examples;
  private final FolderService categories;
  private final ImportService importer;
  private final OperationRepository operations;
  private final Journal journal;
  private final Dispatcher dispatcher;
  private final TransactionalOperator tx;

  private Dto.Item item(final Garment g) {
    return new Dto.Item(
        g.id(),
        g.name(),
        g.kind(),
        g.color(),
        g.style(),
        g.favorite(),
        g.demo(),
        g.photoId(),
        g.presentation(),
        g.categoryId());
  }

  public Mono<Dto.Page> page(final long owner, final boolean demo, final int page, final int size) {
    if (page < 0 || size < 1 || size > Limits.PAGE_SIZE) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    return list(owner, demo, page, size);
  }

  public Mono<Dto.Page> list(final long owner, final boolean demo, final int page, final int size) {
    final var init = demo ? examples.seed(owner) : Mono.<Void>empty();
    return init.thenMany(garments.list(owner, demo, size, page))
        .map(this::item)
        .collectList()
        .flatMap(
            items -> {
              // Полный гардероб и неполная первая страница уже содержат точное число вещей.
              if (size == 0 || page == 0 && items.size() < size) {
                return Mono.just(new Dto.Page(items, items.size()));
              }
              return garments.countByOwnerAndDemo(owner, demo)
                  .map(total -> new Dto.Page(items, total));
            });
  }

  public Mono<List<Dto.Item>> selected(final long owner, final List<Long> ids) {
    return garments.selected(owner, ids).map(this::item).collectList();
  }

  public Mono<Dto.Item> create(final long owner, final Dto.Edit edit) {
    return createBatch(owner, List.of(edit)).flatMap(this::first);
  }

  private Mono<Dto.Item> first(final List<Dto.Item> result) {
    return result.isEmpty() ? missing() : Mono.just(result.getFirst());
  }

  private <T> Mono<T> missing() {
    return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Вещь уже удалена."));
  }

  public Mono<List<Dto.Item>> createBatch(final long owner, final List<Dto.Edit> edits) {
    if (edits.stream().map(Dto.Edit::draft).distinct().count() != edits.size()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "У каждой вещи должно быть своё фото.");
    }
    if (edits.stream().anyMatch(e -> e.draft() == null)) {
      throw new ResponseStatusException(HttpStatus.GONE);
    }
    return categories
        .check(owner, edits)
        .then(Mono.defer(() -> importer.submit(owner, edits, null, false)))
        .map(list -> list.stream().map(this::item).toList());
  }

  public Mono<Dto.Item> update(final long owner, final long id, final Dto.Edit edit) {
    return garments
        .selected(owner, List.of(id))
        .singleOrEmpty()
        .switchIfEmpty(missing())
        .flatMap(
            old -> {
              if (old.demo() && edit.draft() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
              }
              final var edits = List.of(edit);
              return categories
                  .check(owner, edits)
                  .then(
                      Mono.defer(
                          () ->
                              edit.draft() == null
                                  ? garments.store(
                                      importer.garment(owner, edit, old, old.demo()), null)
                                  : importer.submit(owner, edits, old, false).map(List::getFirst)))
                  .switchIfEmpty(missing())
                  .map(this::item);
            });
  }

  public Mono<Dto.Item> favorite(final long owner, final long id, final boolean value) {
    return garments.favorite(owner, id, value).switchIfEmpty(missing()).map(this::item);
  }

  public Mono<Void> delete(final long owner, final long id) {
    return operations
        .lock(owner)
        .then(garments.delete(owner, id))
        .switchIfEmpty(missing())
        .flatMap(
            g -> {
              final var correlation = UUID.randomUUID();
              return journal
                  .append(Event.deletion(owner, id, g.photoId(), Event.MEDIA, correlation))
                  .then(
                      journal.append(
                          Event.deletion(owner, id, g.photoId(), Event.OUTFIT, correlation)));
            })
        .as(tx::transactional)
        .then(dispatcher.dispatch());
  }
}
