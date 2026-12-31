package ru.lookbook.repository;

import java.util.UUID;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Photo;

/** Изменение снимков. Версии удаляются каскадно, триггер планирует очистку файлов. */
public interface PhotoRepository extends Repository<Photo, UUID> {
  Mono<Void> deleteByOwnerIdAndId(long ownerId, UUID id);

  /** Атомарно регистрирует новый снимок, не меняя владельца существующего. */
  @Modifying
  @Query("INSERT INTO photos(id, owner_id) VALUES(:photo, :owner) ON CONFLICT DO NOTHING")
  Mono<Void> register(long owner, UUID photo);

  /** Удерживает блокировку до публикации версии, чтобы параллельные записи получили разные номера. */
  @Query("SELECT id FROM photos WHERE id=:photo AND owner_id=:owner FOR UPDATE")
  Mono<UUID> lock(long owner, UUID photo);

  /** Вычисляет номер и добавляет версию одним запросом под блокировкой снимка. */
  @Modifying
  @Query("""
      INSERT INTO photo_versions(photo_id, number, operation, object_key, media_type)
      SELECT :photo, coalesce(max(number), 0)+1, :operation, :key, :mime
      FROM photo_versions WHERE photo_id=:photo
      """)
  Mono<Void> append(UUID photo, UUID operation, String key, String mime);
}
