package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.Folders;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.entity.FolderState;
import ru.lookbook.repository.FolderRepository;
import ru.lookbook.repository.GarmentRepository;
import ru.platform.Json;
import ru.platform.Peer;

/** Наследование категорий, личные правки и снятие недействительных назначений. */
@Service
@RequiredArgsConstructor
public class FolderService {
  private final FolderRepository folders;
  private final GarmentRepository garments;
  private final Peer peer;
  private final Json json;
  private final TransactionalOperator tx;

  Mono<Settings> settings(final long owner) {
    return peer.get("outfit-service", "/internal/v1/settings", owner, Settings.class);
  }

  private Folders read(final Settings rules, final FolderState state) {
    final boolean inherited = state.categories() == null;
    return new Folders(
        state.revision() + "-" + (inherited ? rules.revision().toString() : "personal"),
        inherited,
        inherited ? rules.categories() : List.of(json.read(state.categories(), Category[].class)));
  }

  Mono<Folders> current(final long owner, final Settings rules) {
    return folders.current(owner).map(f -> read(rules, f));
  }

  Mono<Void> check(final long owner, final List<Dto.Edit> edits) {
    final var ids =
        edits.stream().map(Dto.Edit::categoryId).filter(java.util.Objects::nonNull).toList();
    if (ids.isEmpty()) {
      return Mono.empty();
    }
    return settings(owner)
        .flatMap(r -> current(owner, r))
        .filter(f -> f.categories().stream().map(Category::id).toList().containsAll(ids))
        .switchIfEmpty(Mono.error(conflict()))
        .then();
  }

  private ResponseStatusException conflict() {
    return new ResponseStatusException(
        HttpStatus.CONFLICT, "Категории изменились. Обновите страницу.");
  }

  private Mono<Void> clearRemoved(final long owner, final List<String> removed) {
    return removed.isEmpty() ? Mono.empty() : garments.reset(owner, removed.toArray(String[]::new));
  }

  public Mono<Folders> change(final long owner, final Folders edit) {
    return settings(owner)
        .flatMap(
            rules ->
                folders
                    .current(owner)
                    .flatMap(
                        state -> {
                          final var old = read(rules, state);
                          if (!edit.version().equals(old.version())) {
                            throw conflict();
                          }
                          final var next =
                              edit.inherited()
                                  ? rules.categories()
                                  : SettingsValidationService.categories(
                                      edit.categories(), old.categories());
                          final var removed =
                              old.categories().stream()
                                  .map(Category::id)
                                  .filter(id -> next.stream().noneMatch(c -> id.equals(c.id())))
                                  .toList();

                          final var contents = edit.inherited() ? null : json.write(next);
                          return folders
                              .save(new FolderState(owner, state.revision(), contents))
                              .onErrorMap(OptimisticLockingFailureException.class, error -> conflict())
                              .onErrorMap(DuplicateKeyException.class, error -> conflict())
                              .flatMap(
                                  updated ->
                                      clearRemoved(owner, removed).thenReturn(read(rules, updated)));
                        })
                    .as(tx::transactional));
  }
}
