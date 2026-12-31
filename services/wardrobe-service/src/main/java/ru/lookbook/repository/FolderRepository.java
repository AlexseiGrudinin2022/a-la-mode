package ru.lookbook.repository;

import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.FolderState;

/** Ключом служит владелец, устаревшие правки блокирует версия записи. */
public interface FolderRepository extends Repository<FolderState, Long> {
  Mono<FolderState> findById(Long owner);

  Mono<FolderState> save(FolderState state);

  default Mono<FolderState> current(final long owner) {
    return findById(owner).defaultIfEmpty(new FolderState(owner, 0, null));
  }
}
