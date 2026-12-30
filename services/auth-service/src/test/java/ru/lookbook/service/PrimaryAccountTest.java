package ru.lookbook.service;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.entity.Account;
import ru.lookbook.repository.AccountRepository;
import ru.platform.Peer;

/** Защита основной учётной записи не зависит от порядка выдачи идентификаторов. */
class PrimaryAccountTest {
  @Test
  void protectsBootstrapLoginRegardlessOfId() {
    final var accounts = Mockito.mock(AccountRepository.class);
    final var service =
        new UserManagementService(
            accounts,
            Mockito.mock(CredentialsService.class),
            Mockito.mock(Peer.class),
            new AdminSettings("test"));
    Mockito.when(accounts.byId(42L))
        .thenReturn(Mono.just(new Account(42, "admin", "", Role.ADMIN)));
    Mockito.when(accounts.byId(1L))
        .thenReturn(Mono.just(new Account(1, "visitor", "", Role.VISITOR)));
    Mockito.when(accounts.role(1L, Role.ADMIN))
        .thenReturn(Mono.just(new Account(1, "visitor", "", Role.ADMIN)));
    StepVerifier.create(service.role(2, 42, Role.VISITOR))
        .expectError(ResponseStatusException.class)
        .verify();
    Mockito.verify(accounts, Mockito.never()).role(42L, Role.VISITOR);
    StepVerifier.create(service.role(2, 1, Role.ADMIN))
        .expectNextMatches(a -> a.role() == Role.ADMIN && !a.primary())
        .verifyComplete();
  }
}
