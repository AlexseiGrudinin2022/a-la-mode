package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.contract.auth.api.AuthApi;
import ru.contract.auth.model.Account;
import ru.contract.auth.model.Credentials;
import ru.lookbook.dto.Dto;
import ru.lookbook.service.UserManagementService;

/** Внутренний контракт для шлюза и проверки аудитории мероприятий. */
@RestController
@RequiredArgsConstructor
public class AuthenticationController implements AuthApi {
  private final UserManagementService service;

  private Account account(final Dto.Account a) {
    return new Account().id(a.id()).login(a.login()).role(a.role().name()).primary(a.primary());
  }

  private Dto.Credentials input(final Credentials c) {
    return new Dto.Credentials(c.getLogin(), c.getPassword());
  }

  @Override
  public Mono<Account> findAccount(final Long id, final ServerWebExchange exchange) {
    return service.find(id).map(this::account);
  }

  @Override
  public Mono<Account> login(final Mono<Credentials> body, final ServerWebExchange exchange) {
    return body.map(this::input).flatMap(service::login).map(this::account);
  }

  @Override
  public Mono<Account> register(final Mono<Credentials> body, final ServerWebExchange exchange) {
    return body.map(this::input).flatMap(service::register).map(this::account);
  }

  @GetMapping("/internal/v1/audience")
  public Flux<Long> audience() {
    return service.list().map(Dto.Account::id);
  }
}
