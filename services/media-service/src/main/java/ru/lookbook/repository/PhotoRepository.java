package ru.lookbook.repository;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Version;

/** Публикует все версии одной операции атомарно после завершения загрузки в S3. */
@Repository
@RequiredArgsConstructor
public class PhotoRepository {
  private final DatabaseClient db;
  private final FileRepository files;
  private final TransactionalOperator tx;

  public Mono<Boolean> committed(final long owner, final UUID id) {
    return db.sql("SELECT 1 FROM reservations WHERE owner_id=:o AND operation=:i")
        .bind("o", owner)
        .bind("i", id)
        .map(row -> 1)
        .one()
        .hasElement();
  }

  public Mono<Void> commit(final long owner, final UUID id, final List<Version> versions) {
    return db.sql("INSERT INTO reservations VALUES(:i,:o) ON CONFLICT DO NOTHING")
        .bind("i", id)
        .bind("o", owner)
        .fetch()
        .rowsUpdated()
        .flatMap(
            n ->
                n == 0
                    ? committed(owner, id)
                        .filter(Boolean::booleanValue)
                        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.CONFLICT)))
                        .then()
                    : Flux.fromIterable(versions).concatMap(v -> append(owner, id, v)).then())
        .as(tx::transactional);
  }

  private Mono<Void> append(final long owner, final UUID op, final Version version) {
    final var photo = version.photo();
    return db.sql("INSERT INTO photos VALUES(:p,:o) ON CONFLICT DO NOTHING")
        .bind("p", photo)
        .bind("o", owner)
        .fetch()
        .rowsUpdated()
        .then(
            db.sql("SELECT id FROM photos WHERE id=:p AND owner_id=:o FOR UPDATE")
                .bind("p", photo)
                .bind("o", owner)
                .map(row -> 1)
                .one()
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.CONFLICT))))
        .then(files.retain(version.file().objectKey()))
        .then(
            db.sql(
                    """
  INSERT INTO photo_versions(photo_id,number,operation,object_key,media_type)
  SELECT :p,coalesce(max(number),0)+1,:op,:key,:mime FROM photo_versions WHERE photo_id=:p
""")
                .bind("p", photo)
                .bind("op", op)
                .bind("key", version.file().objectKey())
                .bind("mime", version.mediaType())
                .fetch()
                .rowsUpdated())
        .then();
  }

  public Flux<Version> versions(final long owner, final UUID photo) {
    return db.sql(
            "SELECT * FROM photo_history WHERE owner_id=:o AND photo_id=:p ORDER BY number DESC")
        .bind("o", owner)
        .bind("p", photo)
        .map(
            r ->
                new Version(
                    photo,
                    r.get("number", Integer.class),
                    r.get("saved_at", java.time.Instant.class),
                    r.get("media_type", String.class),
                    FileRepository.map(r)))
        .all();
  }

  public Mono<Void> remove(final long owner, final UUID photo) {
    return db.sql("DELETE FROM photos WHERE owner_id=:o AND id=:p")
        .bind("o", owner)
        .bind("p", photo)
        .fetch()
        .rowsUpdated()
        .then();
  }
}
