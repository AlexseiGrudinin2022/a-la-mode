package ru.lookbook.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import ru.lookbook.entity.Photo;

/** Управляет постоянными идентификаторами фото и блокировками для записи версий. */
public interface PhotoRepository extends JpaRepository<Photo, UUID> {
  /** Последовательно выполняет изменение или удаление одного фото с проверкой владельца. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Photo> findByIdAndOwnerId(UUID id, long ownerId);
}
