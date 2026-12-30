package ru.platform;

import reactor.core.publisher.Mono;

/** Локальный эффект в одной транзакции с регистрацией входящего сообщения. */
public interface EventHandler {
  Mono<Void> handle(Event event);
}
