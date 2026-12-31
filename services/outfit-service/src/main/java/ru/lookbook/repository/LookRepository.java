package ru.lookbook.repository;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Look;

/** Читает образы владельца и синхронизирует их запись с удалением вещей. */
public interface LookRepository extends Repository<Look, Long> {
  Flux<Look> findByOwnerAndDemoOrderByIdDesc(long owner, boolean demo);

  Mono<Void> deleteByOwnerAndId(long owner, long id);

  /** Блокировка действует только в границах транзакции конкретного владельца. */
  @Query("SELECT 1 FROM pg_advisory_xact_lock(:owner)")
  Mono<Integer> lock(long owner);

  /** Одна команда проверяет все вещи и возвращает идентификатор только при успешной вставке. */
  @Query("""
      INSERT INTO looks(owner_id,demo,occasion,season,temperature,items)
      SELECT :owner,:demo,:occasion,:season,:temperature,:items
      WHERE NOT EXISTS (SELECT 1 FROM deleted_garments WHERE id=ANY(:items))
      RETURNING id
      """)
  Mono<Long> insertIfActive(
      long owner, boolean demo, String occasion, String season, Integer temperature, Long[] items);

  /** Повторное событие удаления безопасно и при уже зафиксированном маркере. */
  @Modifying
  @Query("INSERT INTO deleted_garments(id) VALUES (:item) ON CONFLICT DO NOTHING")
  Mono<Void> markDeleted(long item);

  /** Оператор включения массива позволяет PostgreSQL использовать GIN-индекс look_items. */
  @Modifying
  @Query("DELETE FROM looks WHERE owner_id=:owner AND items @> :items")
  Mono<Void> deleteContaining(long owner, Long[] items);

  /** Не удерживает соединение во время получения гардероба по сети. */
  @Transactional
  default Mono<Long> store(final Look look) {
    return lock(look.getOwner())
        .then(
            insertIfActive(
                look.getOwner(),
                look.isDemo(),
                look.getOccasion(),
                look.getSeason() == null ? null : look.getSeason().name(),
                look.getTemperature(),
                look.getItems().toArray(Long[]::new)));
  }

  /** Удаление комплектов и отметка об удалённой вещи выполняются вместе. */
  @Transactional
  default Mono<Void> invalidate(final long owner, final long item) {
    return lock(owner).then(markDeleted(item)).then(deleteContaining(owner, new Long[] {item}));
  }
}
