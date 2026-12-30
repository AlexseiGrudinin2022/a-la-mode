package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.entity.RecipeIndex;

/** Сериализует конкурирующие изменения индекса одного владельца в короткой транзакции. */
@Repository
@RequiredArgsConstructor
public class RecipeRepository {
  private final DatabaseClient db;
  private final FileRepository files;
  private final TransactionalOperator tx;
  private static final String QUERY =
      """
      SELECT * FROM photo_recipes r JOIN stored_files f USING(owner_id,object_key)
      WHERE owner_id=:o AND version=:v AND
      """;

  public Flux<RecipeIndex> find(final long owner, final String fingerprint) {
    var query =
        db.sql(QUERY + (fingerprint == null ? "silhouette IS NOT NULL" : "fingerprint=:f"))
            .bind("o", owner)
            .bind("v", PhotoRecipe.VERSION);
    if (fingerprint != null) {
      query = query.bind("f", fingerprint);
    }
    return query
        .map(
            row ->
                new RecipeIndex(
                    FileRepository.map(row),
                    row.get("fingerprint", String.class),
                    row.get("silhouette", String.class),
                    java.util.Optional.ofNullable(row.get("kind", String.class))
                        .map(Kind::valueOf)
                        .orElse(null)))
        .all();
  }

  public Mono<Void> save(final long owner, final RecipeIndex index, final int capacity) {
    final var lock =
        db.sql("SELECT pg_advisory_xact_lock(:o)").bind("o", owner).map(row -> 1).one();
    final var trim =
        db.sql(
                """
DELETE FROM photo_recipes WHERE owner_id=:o AND (version<>:v OR fingerprint=:f OR id IN (
 SELECT id FROM photo_recipes WHERE owner_id=:o AND fingerprint<>:f ORDER BY id DESC OFFSET :n))
""")
            .bind("o", owner)
            .bind("v", PhotoRecipe.VERSION)
            .bind("f", index.getFingerprint())
            .bind("n", capacity - 1);
    final var add =
        db.sql(
                """
                INSERT INTO photo_recipes(owner_id,version,fingerprint,object_key,silhouette,kind)
                VALUES(:o,:v,:f,:k,NULLIF(:s,''),:t)
                """)
            .bind("o", owner)
            .bind("v", PhotoRecipe.VERSION)
            .bind("f", index.getFingerprint())
            .bind("k", index.getFile().objectKey())
            .bind("s", java.util.Objects.toString(index.getSilhouette(), ""))
            .bind("t", index.getKind().name());
    return lock.then(trim.fetch().rowsUpdated())
        .then(files.retain(index.getFile().objectKey()))
        .then(add.fetch().rowsUpdated())
        .then()
        .as(tx::transactional);
  }
}
