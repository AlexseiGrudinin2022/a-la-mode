package ru.lookbook.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.lookbook.entity.PhotoVersion;

/** Выбирает версии по индексу снимка и номера с обязательной проверкой владельца. */
public interface PhotoVersionRepository extends JpaRepository<PhotoVersion, Long> {
  /** Получает наиболее поздний адрес без чтения всей истории. */
  @EntityGraph(attributePaths = "file")
  Optional<PhotoVersion> findFirstByPhotoIdAndOwnerIdOrderByRevisionDesc(
      UUID photoId, long ownerId);

  /** Возвращает одну историческую версию, если снимок принадлежит пользователю. */
  @EntityGraph(attributePaths = "file")
  Optional<PhotoVersion> findByPhotoIdAndOwnerIdAndRevision(
      UUID photoId, long ownerId, int revision);

  /** Выдаёт историю от последнего сохранения к первому. */
  @EntityGraph(attributePaths = "file")
  List<PhotoVersion> findByPhotoIdAndOwnerIdOrderByRevisionDesc(UUID photoId, long ownerId);
}
