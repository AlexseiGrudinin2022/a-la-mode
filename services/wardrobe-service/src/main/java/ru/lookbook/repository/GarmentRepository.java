package ru.lookbook.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Garment;
import ru.lookbook.entity.Operation;

/** Запросы гардероба. Владелец обязателен для каждой выборки и записи. */
public interface GarmentRepository extends Repository<Garment, Long> {
  Mono<Boolean> existsByOwnerAndDemoFalse(long owner);

  Mono<Long> countByOwnerAndDemo(long owner, boolean demo);

  Flux<Garment> findByOwnerAndDemoOrderByIdAsc(long owner, boolean demo);

  Flux<Garment> findByOwnerAndDemoOrderByIdDesc(long owner, boolean demo, Pageable page);

  Flux<Garment> findByOwnerAndIdIn(long owner, List<Long> ids);

  Flux<Garment> findByOwnerAndOperationOrderByIdAsc(long owner, UUID operation);

  Mono<Garment> save(Garment garment);

  /** Весь гардероб для подбора читается по порядку добавления, страница начинается с новых вещей. */
  default Flux<Garment> list(final long owner, final boolean demo, final int size, final int page) {
    return size == 0
        ? findByOwnerAndDemoOrderByIdAsc(owner, demo)
        : findByOwnerAndDemoOrderByIdDesc(owner, demo, PageRequest.of(page, size));
  }

  default Flux<Garment> selected(final long owner, final List<Long> ids) {
    return ids.isEmpty() ? Flux.empty() : findByOwnerAndIdIn(owner, ids);
  }

  default Flux<Garment> result(final Operation op) {
    return op.item() == null
        ? findByOwnerAndOperationOrderByIdAsc(op.owner(), op.id())
        : selected(op.owner(), List.of(op.item()));
  }

  /** Новая вещь запоминает операцию, при правке исходная связь сохраняется. */
  default Mono<Garment> store(final Garment g, final UUID operation) {
    return g.id() == null
        ? save(g.withOperation(operation))
        : update(
            g.owner(),
            g.id(),
            g.name(),
            g.kind().name(),
            g.color().name(),
            g.style().name(),
            g.presentation().name(),
            g.categoryId(),
            g.favorite());
  }

  /** RETURNING выдаёт результат правки владельца без второго чтения и гонки с удалением. */
  @Query("""
      UPDATE garments SET name=:name,kind=:kind,color=:color,style=:style,presentation=:presentation,
      category=NULLIF(:category,''),favorite=:favorite
      WHERE id=:id AND owner_id=:owner RETURNING *
      """)
  Mono<Garment> update(
      long owner,
      long id,
      String name,
      String kind,
      String color,
      String style,
      String presentation,
      String category,
      boolean favorite);

  /** Меняет только отметку и возвращает ту же редакцию одним обращением к PostgreSQL. */
  @Query("UPDATE garments SET favorite=:value WHERE id=:id AND owner_id=:owner RETURNING *")
  Mono<Garment> favorite(long owner, long id, boolean value);

  /** Проверка отложенной операции и возврат фото для события входят в одно удаление. */
  @Query("""
      DELETE FROM garments WHERE owner_id=:owner AND id=:id
      AND NOT EXISTS(SELECT 1 FROM operations WHERE item=:id AND changes IS NOT NULL)
      RETURNING *
      """)
  Mono<Garment> delete(long owner, long id);

  /** Снимает все удалённые категории за один проход без загрузки вещей в память. */
  @Modifying
  @Query("UPDATE garments SET category=NULL WHERE owner_id=:owner AND category=ANY(:removed)")
  Mono<Void> reset(long owner, String[] removed);
}
