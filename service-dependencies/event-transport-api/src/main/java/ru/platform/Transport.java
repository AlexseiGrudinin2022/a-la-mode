package ru.platform;

import reactor.core.publisher.Mono;

/** Доставка с подтверждением принимающей стороны. */
public interface Transport {
  Mono<Void> send(Event event);
}
