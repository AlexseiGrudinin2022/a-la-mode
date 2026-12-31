package ru.lookbook.service;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Account;
import ru.lookbook.repository.AccountRepository;
import ru.platform.Peer;

/** Защита основной учётной записи не зависит от порядка выдачи идентификаторов. */
class PrimaryAccountTest {
  private final AccountRepository accounts = Mockito.mock(AccountRepository.class);
  private final CredentialsService credentials = Mockito.mock(CredentialsService.class);
  private final UserManagementService service =
      new UserManagementService(accounts, credentials, Mockito.mock(Peer.class), new AdminSettings("test"));

  @Test
  void authenticatesAgainstWinnerOfConcurrentBootstrap() {
    final var first = new AtomicBoolean(true);
    final var winner = new Account(42, "admin", "stored", Role.ADMIN);
    Mockito.when(credentials.normalize("Admin")).thenReturn("admin");
    Mockito.when(credentials.hash("test")).thenReturn("candidate");
    Mockito.when(credentials.matches("test", "stored")).thenReturn(true);
    Mockito.when(accounts.findByLogin("admin"))
        .thenReturn(Mono.defer(() -> first.getAndSet(false) ? Mono.empty() : Mono.just(winner)));
    Mockito.when(accounts.save(new Account(0, "admin", "candidate", Role.ADMIN)))
        .thenReturn(Mono.error(new DuplicateKeyException("login")));
    StepVerifier.create(service.login(new Dto.Credentials("Admin", "test")))
        .expectNext(new Dto.Account(42, "admin", Role.ADMIN, true))
        .verifyComplete();
  }

  @Test
  void duplicateVisitorKeepsConflictStatus() {
    Mockito.when(credentials.normalize("visitor")).thenReturn("visitor");
    Mockito.when(credentials.hash("test")).thenReturn("candidate");
    Mockito.when(accounts.existsByLogin("admin")).thenReturn(Mono.just(true));
    Mockito.when(accounts.save(new Account(0, "visitor", "candidate", Role.VISITOR)))
        .thenReturn(Mono.error(new DuplicateKeyException("login")));
    StepVerifier.create(service.create(new Dto.Credentials("visitor", "test")))
        .expectErrorMatches(e -> e instanceof ResponseStatusException r && r.getStatusCode() == HttpStatus.CONFLICT)
        .verify();
  }

  @Test
  void protectsBootstrapLoginRegardlessOfId() {
    Mockito.when(accounts.findById(42L))
        .thenReturn(Mono.just(new Account(42, "admin", "", Role.ADMIN)));
    Mockito.when(accounts.findById(1L))
        .thenReturn(Mono.just(new Account(1, "visitor", "", Role.VISITOR)));
    Mockito.when(accounts.save(new Account(1, "visitor", "", Role.ADMIN)))
        .thenReturn(Mono.just(new Account(1, "visitor", "", Role.ADMIN)));
    StepVerifier.create(service.role(2, 42, Role.VISITOR))
        .expectError(ResponseStatusException.class)
        .verify();
    Mockito.verify(accounts, Mockito.never()).save(Mockito.any(Account.class));
    StepVerifier.create(service.role(2, 1, Role.ADMIN))
        .expectNextMatches(a -> a.role() == Role.ADMIN && !a.primary())
        .verifyComplete();
  }
}
