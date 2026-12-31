package ru.lookbook.repository;

import org.springframework.data.r2dbc.repository.R2dbcRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Account;

/** Полная запись нужна для входа. Для сеанса и списка запрашиваются только данные профиля. */
public interface AccountRepository extends R2dbcRepository<Account, Long> {
  Mono<Account> findByLogin(String login);

  Mono<Boolean> existsByLogin(String login);

  Mono<Account.Profile> findProfileById(long id);

  Flux<Account.Profile> findAllByOrderByIdAsc();
}
