package ru.lookbook.repository;

import java.time.Instant;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.StoredFile;

/** Защищает привязанные фотографии и сценарии от фонового удаления. */
public interface FileRepository extends Repository<StoredFile, String> {
  /** Возвращает назначенный БД срок в момент вставки, чтобы привязка узнала о захвате файла очисткой. */
  @Query("""
      INSERT INTO stored_files(owner_id, bucket, object_key, checksum, bytes)
      VALUES(:owner, :bucket, :key, :checksum, :size) RETURNING *
      """)
  Mono<StoredFile> reserve(long owner, String bucket, String key, String checksum, int size);

  /** Срок должен совпадать с первоначальным. После захвата очисткой привязка запрещена даже при продлении. */
  @Modifying
  @Query("""
      UPDATE stored_files SET discard_after=NULL
      WHERE owner_id=:owner AND object_key=:key AND discard_after=:deadline AND discard_after>now()
      """)
  Mono<Long> retain(long owner, String key, Instant deadline);

  /** Блокировка SKIP LOCKED не позволяет параллельным обработчикам забрать один и тот же файл. */
  @Query("""
      UPDATE stored_files SET discard_after=now()+:lease * interval '1 millisecond'
      WHERE object_key IN (SELECT object_key FROM stored_files WHERE discard_after<=now()
      ORDER BY discard_after LIMIT :batch FOR UPDATE SKIP LOCKED) RETURNING *
      """)
  Flux<StoredFile> expired(int batch, long lease);

  /** Опоздавший обработчик не может удалить запись, аренду которой уже перехватил другой. */
  Mono<Void> deleteByOwnerIdAndObjectKeyAndDeadline(long ownerId, String objectKey, Instant deadline);
}
