package ru.platform;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import reactor.core.publisher.Mono;

/** Не удерживает транзакцию при отправке. Сбой одного получателя не прерывает пакет. */
@lombok.extern.slf4j.Slf4j
public final class Dispatcher {
  private final Journal journal;
  private final Transport transport;
  private final MeterRegistry metrics;
  private final java.util.concurrent.atomic.AtomicLong age =
      new java.util.concurrent.atomic.AtomicLong();

  Dispatcher(Journal journal, Transport transport, MeterRegistry metrics) {
    this.journal = journal;
    this.transport = transport;
    this.metrics = metrics;
    metrics.gauge("outbox.oldest.seconds", age);
  }

  @Scheduled(fixedDelay = 2000)
  public Mono<Void> dispatch() {
    return Mono.defer(
        () ->
            journal
                .oldest()
                .doOnNext(age::set)
                .thenMany(journal.claim().collectList())
                .flatMapIterable(list -> list)
                .flatMap(this::deliver, 4)
                .then());
  }

  private Mono<Void> deliver(Journal.Lease lease) {
    return transport
        .send(lease.event())
        .timeout(java.time.Duration.ofSeconds(5))
        .thenReturn(true)
        .onErrorResume(
            error -> {
              metrics.counter("outbox.failures").increment();
              log.warn("Доставка {} отложена", lease.event().eventId());
              return Mono.just(false);
            })
        .flatMap(ok -> journal.settle(lease, ok));
  }
}
