package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.FolderState;

/** Проверяет редакцию при записи категорий. */
@Repository
@RequiredArgsConstructor
public class FolderRepository {
  private final DatabaseClient db;

  public Mono<FolderState> current(final long owner) {
    return db.sql("SELECT * FROM folders WHERE owner_id=:o")
        .bind("o", owner)
        .map(r -> new FolderState(r.get("revision", Long.class), r.get("categories", String.class)))
        .one()
        .defaultIfEmpty(new FolderState(0, null));
  }

  public Mono<FolderState> change(final long owner, final long revision, final String categories) {
    return db.sql(
            """
INSERT INTO folders(owner_id,revision,categories) VALUES(:o,1,NULLIF(:c,''))
ON CONFLICT(owner_id) DO UPDATE SET revision=folders.revision+1,categories=excluded.categories
WHERE folders.revision=:v RETURNING *
""")
        .bind("o", owner)
        .bind("v", revision)
        .bind("c", categories)
        .map(r -> new FolderState(r.get("revision", Long.class), r.get("categories", String.class)))
        .one();
  }
}
