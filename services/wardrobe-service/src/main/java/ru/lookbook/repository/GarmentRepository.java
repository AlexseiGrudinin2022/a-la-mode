package ru.lookbook.repository;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.entity.Garment;
import ru.lookbook.entity.Operation;

/** Запросы гардероба. Владелец обязателен для каждой выборки и записи. */
@Repository
@RequiredArgsConstructor
public class GarmentRepository {
  private final DatabaseClient db;

  private Garment map(final io.r2dbc.spi.Readable r) {
    return new Garment(
        r.get("id", Long.class),
        r.get("owner_id", Long.class),
        r.get("demo", Boolean.class),
        r.get("photo", UUID.class),
        r.get("name", String.class),
        Kind.valueOf(r.get("kind", String.class)),
        Color.valueOf(r.get("color", String.class)),
        Style.valueOf(r.get("style", String.class)),
        Presentation.valueOf(r.get("presentation", String.class)),
        r.get("category", String.class),
        r.get("favorite", Boolean.class));
  }

  public Mono<Long> count(final long owner, final boolean demo) {
    return db.sql("SELECT count(*) FROM garments WHERE owner_id=:o AND demo=:d")
        .bind("o", owner)
        .bind("d", demo)
        .map(r -> r.get(0, Long.class))
        .one();
  }

  public Flux<Garment> list(
      final long owner, final boolean demo, final int size, final long offset) {
    var sql =
        db.sql(
                "SELECT * FROM garments WHERE owner_id=:o AND demo=:d "
                    + (size == 0 ? "ORDER BY id" : "ORDER BY id DESC LIMIT :n OFFSET :off"))
            .bind("o", owner)
            .bind("d", demo);
    if (size > 0) {
      sql = sql.bind("n", size).bind("off", offset);
    }
    return sql.map(this::map).all();
  }

  public Flux<Garment> selected(final long owner, final List<Long> ids) {
    return db.sql("SELECT * FROM garments WHERE owner_id=:o AND id=ANY(:ids)")
        .bind("o", owner)
        .bind("ids", ids.toArray(Long[]::new))
        .map(this::map)
        .all();
  }

  public Flux<Garment> result(final Operation op) {
    if (op.item() != null) {
      return selected(op.owner(), List.of(op.item()));
    }
    return db.sql("SELECT * FROM garments WHERE owner_id=:o AND operation=:op ORDER BY id")
        .bind("o", op.owner())
        .bind("op", op.id())
        .map(this::map)
        .all();
  }

  public Mono<Garment> save(final Garment g, final UUID operation) {
    final var sql =
        g.id() == null
            ? db.sql(
                    """
 INSERT INTO garments(owner_id,demo,photo,operation,name,kind,color,style,presentation,category,favorite)
 VALUES(:o,:d,:p,:op,:name,:k,:c,:s,:v,NULLIF(:a,''),:f) RETURNING *
""")
                .bind("d", g.demo())
                .bind("p", g.photoId())
                .bind("op", operation)
            : db.sql(
                    """
 UPDATE garments SET name=:name,kind=:k,color=:c,style=:s,presentation=:v,category=NULLIF(:a,''),favorite=:f
 WHERE id=:i AND owner_id=:o RETURNING *
""")
                .bind("i", g.id());
    return sql.bind("o", g.owner())
        .bind("name", g.name())
        .bind("k", g.kind().name())
        .bind("c", g.color().name())
        .bind("s", g.style().name())
        .bind("v", g.presentation().name())
        .bind("a", java.util.Objects.toString(g.categoryId(), ""))
        .bind("f", g.favorite())
        .map(this::map)
        .one();
  }

  public Mono<Garment> favorite(final long owner, final long id, final boolean value) {
    return db.sql("UPDATE garments SET favorite=:v WHERE id=:i AND owner_id=:o RETURNING *")
        .bind("o", owner)
        .bind("i", id)
        .bind("v", value)
        .map(this::map)
        .one();
  }

  public Mono<Garment> delete(final long owner, final long id) {
    return db.sql(
            """
            DELETE FROM garments WHERE owner_id=:o AND id=:i
            AND NOT EXISTS(SELECT 1 FROM operations WHERE item=:i AND changes IS NOT NULL)
            RETURNING *
            """)
        .bind("o", owner)
        .bind("i", id)
        .map(this::map)
        .one();
  }

  public Mono<Void> reset(final long owner, final List<String> removed) {
    return db.sql("UPDATE garments SET category=NULL WHERE owner_id=:o AND category=ANY(:removed)")
        .bind("o", owner)
        .bind("removed", removed.toArray(String[]::new))
        .fetch()
        .rowsUpdated()
        .then();
  }
}
