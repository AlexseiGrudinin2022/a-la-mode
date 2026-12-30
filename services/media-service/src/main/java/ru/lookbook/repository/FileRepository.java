package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.StoredFile;

/** Запись создаётся раньше загрузки. Непривязанные объекты подлежат повторной очистке. */
@Repository
@RequiredArgsConstructor
public class FileRepository {
  private final DatabaseClient db;

  public static StoredFile map(final io.r2dbc.spi.Readable row) {
    return new StoredFile(
        row.get("owner_id", Long.class),
        row.get("bucket", String.class),
        row.get("object_key", String.class),
        row.get("checksum", String.class),
        row.get("bytes", Integer.class));
  }

  public Mono<Long> reserve(final StoredFile f) {
    return db.sql(
            "INSERT INTO stored_files(owner_id,bucket,object_key,checksum,bytes)"
                + " VALUES(:o,:b,:k,:c,:n)")
        .bind("o", f.ownerId())
        .bind("b", f.bucket())
        .bind("k", f.objectKey())
        .bind("c", f.checksum())
        .bind("n", f.bytes())
        .fetch()
        .rowsUpdated();
  }

  public Mono<Void> retain(final String key) {
    return db.sql(
            "UPDATE stored_files SET discard_after=NULL WHERE object_key=:k AND"
                + " discard_after>now()")
        .bind("k", key)
        .fetch()
        .rowsUpdated()
        .filter(n -> n == 1)
        .switchIfEmpty(Mono.error(new IllegalStateException()))
        .then();
  }

  public Flux<StoredFile> expired(final int batchSize, final java.time.Duration lease) {
    return db.sql(
            """
             UPDATE stored_files SET discard_after=now()+ :lease * interval '1 millisecond'
             WHERE object_key IN (SELECT object_key FROM stored_files WHERE discard_after<=now()
             ORDER BY discard_after LIMIT :batch FOR UPDATE SKIP LOCKED) RETURNING *
            """)
        .bind("batch", batchSize)
        .bind("lease", lease.toMillis())
        .map(FileRepository::map)
        .all();
  }

  public Mono<Void> forget(final StoredFile f) {
    return db.sql("DELETE FROM stored_files WHERE object_key=:k AND discard_after IS NOT NULL")
        .bind("k", f.objectKey())
        .fetch()
        .rowsUpdated()
        .then();
  }
}
