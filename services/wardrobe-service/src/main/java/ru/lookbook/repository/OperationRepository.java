package ru.lookbook.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Operation;

/** Повтор запроса использует первоначальные UUID даже при потере ответа медиа. */
@Repository
@RequiredArgsConstructor
public class OperationRepository {
  private final DatabaseClient db;

  private Operation map(final io.r2dbc.spi.Readable row) {
    return new Operation(
        row.get("id", UUID.class),
        row.get("owner_id", Long.class),
        row.get("changes", String.class),
        row.get("item", Long.class));
  }

  public Mono<Operation> start(
      final long owner, final String key, final Long item, final String changes) {
    final var stmt =
        db.sql(
                """
INSERT INTO operations(id,owner_id,request_key,item,changes)
VALUES(gen_random_uuid(),:o,:k,:item,:changes)
ON CONFLICT(owner_id,request_key) DO UPDATE SET retry_at=excluded.retry_at RETURNING *
""")
            .bind("o", owner)
            .bind("k", key)
            .bind("changes", changes);
    return (item == null ? stmt.bindNull("item", Long.class) : stmt.bind("item", item))
        .map(this::map)
        .one();
  }

  public Flux<Operation> pending(final int batchSize) {
    return db.sql(
            """
 UPDATE operations SET retry_at=DEFAULT WHERE id IN
 (SELECT id FROM operations WHERE changes IS NOT NULL AND retry_at<=now() ORDER BY retry_at
 LIMIT :batch FOR UPDATE SKIP LOCKED) RETURNING *
""")
        .bind("batch", batchSize)
        .map(this::map)
        .all();
  }

  public Mono<Boolean> finish(final UUID id) {
    return db.sql("UPDATE operations SET changes=NULL WHERE id=:i AND changes IS NOT NULL")
        .bind("i", id)
        .fetch()
        .rowsUpdated()
        .map(n -> n == 1);
  }

  public Mono<Void> abort(final UUID id) {
    return db.sql("DELETE FROM operations WHERE id=:i AND changes IS NOT NULL")
        .bind("i", id)
        .fetch()
        .rowsUpdated()
        .then();
  }

  public Mono<Void> lock(final long owner) {
    return db.sql("SELECT pg_advisory_xact_lock(:o)").bind("o", owner).map(row -> 1).one().then();
  }
}
