package ru.platform;

import java.util.UUID;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Исходящие записи и дедупликация во входящем журнале. */
public interface Journal {
  /** Маркер аренды защищает от запоздалых ответов предыдущего исполнителя. */
  record Lease(Event event, UUID token) {}

  Mono<Void> append(Event event);

  Flux<Lease> claim();

  Mono<Void> settle(Lease lease, boolean success);

  Mono<Boolean> accept(Event event);

  Mono<Void> retry(UUID id);

  Mono<Long> oldest();
}
