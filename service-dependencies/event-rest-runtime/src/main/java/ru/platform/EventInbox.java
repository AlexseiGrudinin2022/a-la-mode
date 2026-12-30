package ru.platform;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/** Отвечает после commit и при повторной доставке пропускает уже выполненную операцию. */
@RestController
@lombok.RequiredArgsConstructor
public class EventInbox {
  private final Journal journal;
  private final EventHandler handler;
  private final TransactionalOperator tx;
  private final String app;

  @PostMapping("/internal/v1/events")
  public Mono<Void> receive(@RequestBody final Event e) {
    if (!e.validFor(app)) {
      return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT));
    }
    return journal
        .accept(e)
        .flatMap(first -> first ? handler.handle(e) : Mono.empty())
        .as(tx::transactional);
  }
}
