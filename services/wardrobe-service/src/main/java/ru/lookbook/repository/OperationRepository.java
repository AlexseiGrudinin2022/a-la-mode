package ru.lookbook.repository;

import java.util.UUID;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Operation;

/** Повтор запроса использует первоначальные UUID даже при потере ответа медиа. */
public interface OperationRepository extends Repository<Operation, UUID> {
  Mono<Boolean> existsByOwnerAndRequestKeyAndChangesIsNull(long owner, String requestKey);

  Mono<Void> deleteByIdAndChangesIsNotNull(UUID id);

  /** Атомарный повтор возвращает исходный идентификатор и продлевает срок аренды. */
  @Query("""
      INSERT INTO operations(id,owner_id,request_key,item,changes)
      VALUES(gen_random_uuid(),:owner,:key,:item,:changes)
      ON CONFLICT(owner_id,request_key) DO UPDATE SET retry_at=excluded.retry_at RETURNING *
      """)
  Mono<Operation> start(long owner, String key, Long item, String changes);

  /** SKIP LOCKED распределяет пакет между обработчиками до вызова сервиса фотографий. */
  @Query("""
      UPDATE operations SET retry_at=DEFAULT WHERE id IN
      (SELECT id FROM operations WHERE changes IS NOT NULL AND retry_at<=now() ORDER BY retry_at
      LIMIT :batchSize FOR UPDATE SKIP LOCKED) RETURNING *
      """)
  Flux<Operation> pending(int batchSize);

  /** Единственный обработчик, снявший признак ожидания, сохраняет вещи в той же транзакции. */
  @Modifying
  @Query("UPDATE operations SET changes=NULL WHERE id=:id AND changes IS NOT NULL")
  Mono<Boolean> finish(UUID id);

  /** Транзакционная блокировка владельца не допускает удаления вещи во время регистрации замены фото. */
  @Query("SELECT 1 FROM pg_advisory_xact_lock(:owner)")
  Mono<Integer> lock(long owner);
}
