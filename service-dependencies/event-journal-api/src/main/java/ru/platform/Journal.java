package ru.platform;

import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Исходящие записи и дедупликация во входящем журнале. */
public interface Journal {
  /** Маркер аренды защищает от запоздалых ответов предыдущего исполнителя. */
  record Lease(Event event, UUID token) {}

  Mono<Void> append(Event event);

  /** Возраст очереди и ограниченная порция сообщений из одного снимка БД. */
  record Batch(long oldestSeconds, List<Lease> leases) {}

  Mono<Batch> claim();

  Mono<Void> settle(Lease lease, boolean success);

  Mono<Boolean> accept(Event event);
}
