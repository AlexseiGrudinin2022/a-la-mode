package ru.platform;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** Повтор HTTP после потери подтверждения не вызывает повторное действие. */
class EventInboxTest {
  @Test
  void duplicateIsAcknowledgedOnlyOnce() {
    final var journal = Mockito.mock(Journal.class);
    final var handler = Mockito.mock(EventHandler.class);
    final var tx = Mockito.mock(TransactionalOperator.class);
    final var message = Event.deletion(1, 2, UUID.randomUUID(), Event.MEDIA, UUID.randomUUID());
    Mockito.when(tx.transactional(Mockito.<Mono<Void>>any())).thenAnswer(i -> i.getArgument(0));
    Mockito.when(journal.accept(message)).thenReturn(Mono.just(true), Mono.just(false));
    Mockito.when(handler.handle(message)).thenReturn(Mono.empty());
    final var inbox = new EventInbox(journal, handler, tx, Event.MEDIA);
    StepVerifier.create(inbox.receive(message)).verifyComplete();
    StepVerifier.create(inbox.receive(message)).verifyComplete();
    Mockito.verify(handler).handle(message);
    final var other = Event.deletion(1, 2, UUID.randomUUID(), Event.OUTFIT, UUID.randomUUID());
    StepVerifier.create(inbox.receive(other)).expectError(ResponseStatusException.class).verify();
    final var future =
        new Event(
            message.eventId(),
            message.type(),
            1,
            Event.SOURCE,
            Event.MEDIA,
            message.occurredAt(),
            message.correlationId(),
            2,
            2,
            1,
            message.payload());
    StepVerifier.create(inbox.receive(future)).expectError(ResponseStatusException.class).verify();
    Mockito.verifyNoMoreInteractions(handler);
  }
}
