package ru.lookbook.repository;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.entity.Look;

/** Удаление вещи и сохранение образа синхронизируются по владельцу. */
@Repository
@RequiredArgsConstructor
public class LookRepository {
  private final DatabaseClient db;
  private final TransactionalOperator tx;

  private Mono<Integer> lock(final long owner) {
    return db.sql("SELECT pg_advisory_xact_lock(:o)").bind("o", owner).map(row -> 1).one();
  }

  public Mono<Long> save(final Look look) {
    var sql =
        db.sql(
                """
                 INSERT INTO looks(owner_id,demo,occasion,season,temperature,items)
                 SELECT :o,:d,:e,NULLIF(:s,''),:t,:items WHERE NOT EXISTS(
                     SELECT 1 FROM deleted_garments WHERE id=ANY(:items))
                 RETURNING id
                """)
            .bind("o", look.getOwner())
            .bind("d", look.isDemo())
            .bind("e", look.getOccasion())
            .bind("s", java.util.Objects.toString(look.getSeason(), ""))
            .bind("items", look.getItems().toArray(Long[]::new));
    sql =
        look.getTemperature() == null
            ? sql.bindNull("t", Integer.class)
            : sql.bind("t", look.getTemperature());
    return lock(look.getOwner())
        .then(sql.map(r -> r.get("id", Long.class)).one())
        .as(tx::transactional);
  }

  public Flux<Look> list(final long owner, final boolean demo) {
    return db.sql("SELECT * FROM looks WHERE owner_id=:o AND demo=:d ORDER BY id DESC")
        .bind("o", owner)
        .bind("d", demo)
        .map(
            r ->
                new Look(
                    r.get("id", Long.class),
                    owner,
                    demo,
                    r.get("occasion", String.class),
                    java.util.Optional.ofNullable(r.get("season", String.class))
                        .map(Season::valueOf)
                        .orElse(null),
                    r.get("temperature", Integer.class),
                    List.of(r.get("items", Long[].class))))
        .all();
  }

  public Mono<Void> delete(final long owner, final long id) {
    return db.sql("DELETE FROM looks WHERE owner_id=:o AND id=:i")
        .bind("o", owner)
        .bind("i", id)
        .fetch()
        .rowsUpdated()
        .then();
  }

  public Mono<Void> invalidate(final long owner, final long item) {
    return lock(owner)
        .then(
            db.sql("INSERT INTO deleted_garments VALUES(:i) ON CONFLICT DO NOTHING")
                .bind("i", item)
                .fetch()
                .rowsUpdated())
        .then(
            db.sql("DELETE FROM looks WHERE owner_id=:o AND :i=ANY(items)")
                .bind("o", owner)
                .bind("i", item)
                .fetch()
                .rowsUpdated())
        .then();
  }
}
