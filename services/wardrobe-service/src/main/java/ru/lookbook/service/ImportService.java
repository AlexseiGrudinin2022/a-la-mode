package ru.lookbook.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.contract.media.model.Attachment;
import ru.contract.media.model.Receipt;
import ru.contract.media.model.Reservation;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Garment;
import ru.lookbook.entity.Operation;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.OperationRepository;
import ru.platform.Json;
import ru.platform.Peer;

/** Долговечный запрос к медиа. Сетевой вызов всегда вне транзакции гардероба. */
@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
class ImportService {
  private static final int RECOVERY_BATCH_SIZE = 8;
  private final OperationRepository operations;
  private final GarmentRepository garments;
  private final TransactionalOperator tx;
  private final Json json;
  private final Peer peer;

  private record Change(Garment garment, UUID draft, Integer sample) {}

  Mono<List<Garment>> submit(
      final long owner, final List<Dto.Edit> edits, final Garment existing, final boolean demo) {
    final List<Change> changes = new java.util.ArrayList<>();
    for (final var edit : edits) {
      changes.add(
          new Change(
              garment(owner, edit, existing, demo),
              edit.draft(),
              demo ? edits.size() - changes.size() : null));
    }
    final var id = existing == null ? null : existing.id();
    final var key =
        demo
            ? DemoService.REQUEST_KEY
            : id
                + "-"
                + edits.stream()
                    .map(e -> String.valueOf(e.draft()))
                    .collect(java.util.stream.Collectors.joining(","));
    final var check =
        id == null
            ? Mono.empty()
            : garments
                .selected(owner, List.of(id))
                .singleOrEmpty()
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)));
    return operations
        .lock(owner)
        .then(check)
        .then(operations.start(owner, key, id, json.write(changes)))
        .as(tx::transactional)
        .onErrorMap(
            org.springframework.dao.DuplicateKeyException.class,
            e -> new ResponseStatusException(HttpStatus.CONFLICT, "Сохранение уже выполняется."))
        .flatMap(this::resume);
  }

  Garment garment(final long owner, final Dto.Edit edit, final Garment old, final boolean demo) {
    final var presentation =
        old != null && edit.presentation() == null && edit.kind() == old.kind()
            ? old.presentation()
            : edit.presentation();
    return new Garment(
        old == null ? null : old.id(),
        owner,
        demo,
        old == null ? UUID.randomUUID() : old.photoId(),
        old == null ? null : old.operation(),
        edit.name().strip(),
        edit.kind(),
        edit.color(),
        edit.style(),
        PresentationPolicy.choice(edit.kind(), presentation, demo),
        edit.categoryId(),
        edit.favorite());
  }

  private Mono<List<Garment>> resume(final Operation op) {
    if (op.changes() == null) {
      return garments.result(op).collectList();
    }
    final var changes = List.of(json.read(op.changes(), Change[].class));
    final var files =
        changes.stream()
            .map(c -> new Attachment().photo(c.garment.photoId()).draft(c.draft).sample(c.sample))
            .toList();
    final var request = new Reservation().operation(op.id()).files(files);
    return peer.post(
            "media-service", "/internal/v1/reservations", op.owner(), request, Receipt.class)
        .filter(receipt -> op.id().equals(receipt.getOperation()))
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.BAD_GATEWAY)))
        .onErrorResume(
            ResponseStatusException.class,
            e ->
                e.getStatusCode().is4xxClientError()
                    ? operations.deleteByIdAndChangesIsNotNull(op.id()).then(Mono.error(e))
                    : Mono.error(e))
        .flatMap(
            receipt ->
                operations
                    .finish(op.id())
                    .flatMapMany(
                        first ->
                            first
                                ? Flux.fromIterable(changes)
                                    .concatMap(c -> garments.store(c.garment, op.id()))
                                : garments.result(op))
                    .collectList()
                    .as(tx::transactional));
  }

  @org.springframework.scheduling.annotation.Scheduled(
      fixedDelayString = "${wardrobe.recovery-delay:20s}")
  Mono<Void> recover() {
    return Flux.defer(() -> operations.pending(RECOVERY_BATCH_SIZE))
        .collectList()
        .flatMapIterable(list -> list)
        .concatMap(
            op ->
                resume(op)
                    .onErrorResume(
                        e -> {
                          log.warn("Ошибка повторного сохранения {}", op.id());
                          return Mono.empty();
                        }))
        .then();
  }
}
