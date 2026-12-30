package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Purchase;

/** Обновляет состояние по уникальному сочетанию владельца, режима и товара. */
@Repository
@RequiredArgsConstructor
public class PurchaseRepository {
  private final DatabaseClient db;

  private Purchase map(final io.r2dbc.spi.Readable row) {
    return new Purchase(
        row.get("id", Long.class),
        row.get("product", String.class),
        row.get("bought", Boolean.class),
        row.get("style", String.class),
        row.get("air", String.class));
  }

  public Flux<Purchase> list(final long owner, final boolean demo) {
    return db.sql("SELECT * FROM purchases WHERE owner_id=:o AND demo=:d ORDER BY id DESC")
        .bind("o", owner)
        .bind("d", demo)
        .map(this::map)
        .all();
  }

  public Mono<Purchase> put(
      final long owner,
      final String key,
      final boolean demo,
      final boolean bought,
      final String style,
      final String air) {
    return db.sql(
            """
  INSERT INTO purchases(owner_id,product,demo,bought,style,air) VALUES(:o,:p,:d,:b,:style,:air)
  ON CONFLICT(owner_id,demo,product) DO UPDATE SET bought=excluded.bought RETURNING *
""")
        .bind("o", owner)
        .bind("p", key)
        .bind("d", demo)
        .bind("b", bought)
        .bind("style", style)
        .bind("air", air)
        .map(this::map)
        .one();
  }

  public Mono<Void> delete(final long owner, final long id) {
    return db.sql("DELETE FROM purchases WHERE owner_id=:o AND id=:i")
        .bind("o", owner)
        .bind("i", id)
        .fetch()
        .rowsUpdated()
        .then();
  }
}
