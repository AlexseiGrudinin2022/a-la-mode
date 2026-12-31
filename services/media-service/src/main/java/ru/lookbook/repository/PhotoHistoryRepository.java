package ru.lookbook.repository;

import java.util.UUID;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Version;

/** Доступ к истории всегда ограничен владельцем и снимком. */
public interface PhotoHistoryRepository extends Repository<Version.Snapshot, String> {
  Mono<Version.Snapshot> findFirstByOwnerIdAndPhotoIdOrderByNumberDesc(long ownerId, UUID photoId);

  Mono<Version.Snapshot> findByOwnerIdAndPhotoIdAndNumber(long ownerId, UUID photoId, int number);

  /** Узкая выборка для списка без соединения с stored_files на каждой версии. */
  @Query("""
      SELECT v.number, v.saved_at
      FROM photos p JOIN photo_versions v ON p.id=v.photo_id
      WHERE p.owner_id=:owner AND p.id=:photo ORDER BY v.number DESC
      """)
  Flux<Version.Summary> versions(long owner, UUID photo);
}
