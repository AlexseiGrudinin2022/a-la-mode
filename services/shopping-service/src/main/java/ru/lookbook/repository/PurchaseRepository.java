package ru.lookbook.repository;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Purchase;

/** Доступ к покупкам только в границах владельца. */
public interface PurchaseRepository extends Repository<Purchase, Long> {
  Flux<Purchase> findAllByOwnerIdAndDemoOrderByIdDesc(long ownerId, boolean demo);

  Mono<Void> deleteByOwnerIdAndId(long ownerId, long id);

  /**
   * Одним запросом добавляет позицию или меняет отметку покупки при конкурирующих записях.
   * При совпадении сохраняет исходные стиль и погоду и возвращает фактический идентификатор.
   */
  @Query("""
      INSERT INTO purchases(owner_id,product,demo,bought,style,air)
      VALUES(:owner,:product,:demo,:bought,:style,:air)
      ON CONFLICT(owner_id,demo,product) DO UPDATE SET bought=excluded.bought
      RETURNING *
      """)
  Mono<Purchase> put(long owner, String product, boolean demo, boolean bought, String style, String air);
}
