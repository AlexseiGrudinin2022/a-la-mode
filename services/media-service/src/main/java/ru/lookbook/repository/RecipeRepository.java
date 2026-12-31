package ru.lookbook.repository;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.RecipeIndex;

/** Хранит индекс личных сценариев и получает параметры файлов без дополнительных обращений. */
public interface RecipeRepository extends Repository<RecipeIndex, Long> {
  /** Одно соединение вместо отдельного чтения файла для каждой найденной записи. */
  String WITH_FILES = """
      SELECT r.*, f.bucket, f.checksum, f.bytes
      FROM photo_recipes r JOIN stored_files f USING(owner_id, object_key)
      WHERE r.owner_id=:owner AND r.version=:version
      """;

  @Query(WITH_FILES + " AND r.fingerprint=:fingerprint")
  Mono<RecipeIndex> exact(long owner, int version, String fingerprint);

  @Query(WITH_FILES + " AND r.silhouette IS NOT NULL")
  Flux<RecipeIndex> templates(long owner, int version);

  /** Блокировка до конца транзакции защищает лимит владельца даже при пустом индексе. */
  @Query("SELECT 1 FROM pg_advisory_xact_lock(:owner)")
  Mono<Integer> lock(long owner);

  /** Под блокировкой освобождает место для новой записи одним проходом без передачи ключей в Java. */
  @Modifying
  @Query("""
      DELETE FROM photo_recipes WHERE owner_id=:owner AND (
        version<>:version OR fingerprint=:fingerprint OR id IN (
          SELECT id FROM photo_recipes
          WHERE owner_id=:owner AND version=:version AND fingerprint<>:fingerprint
          ORDER BY id DESC OFFSET :remaining))
      """)
  Mono<Void> trim(long owner, int version, String fingerprint, int remaining);

  Mono<RecipeIndex> save(RecipeIndex entry);
}
