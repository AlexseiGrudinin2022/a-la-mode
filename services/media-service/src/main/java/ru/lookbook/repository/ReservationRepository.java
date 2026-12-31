package ru.lookbook.repository;

import java.util.UUID;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.PhotoReservation;

/** Идемпотентность публикации при повторном обращении гардероба. */
public interface ReservationRepository extends Repository<PhotoReservation, UUID> {
  Mono<Boolean> existsByOwnerIdAndOperation(long ownerId, UUID operation);

  /** Только первый запрос получает право добавить версии. Конфликт не прерывает транзакцию. */
  @Modifying
  @Query("INSERT INTO reservations(operation, owner_id) VALUES(:operation, :owner) ON CONFLICT DO NOTHING")
  Mono<Long> reserve(long owner, UUID operation);
}
