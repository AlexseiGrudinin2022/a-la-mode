package ru.lookbook.service;

import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Account;
import ru.lookbook.repository.AccountRepository;
import ru.platform.Peer;

/** Управляет посетителями и защищает исходную учётную запись администратора. */
@Service
@RequiredArgsConstructor
public class UserManagementService {
  private static final String PRIMARY_LOGIN = "admin";
  private static final Pattern NAME =
      Pattern.compile("[a-zа-яё0-9._-]{%d,%d}".formatted(Limits.LOGIN_MIN, Limits.LOGIN_MAX));
  private final AccountRepository accounts;

  private final CredentialsService credentials;
  private final Peer peer;

  @org.springframework.beans.factory.annotation.Value("${app.admin.password}")
  private String password;

  private Dto.Account dto(Account account) {
    return new Dto.Account(
        account.id(), account.login(), account.role(), PRIMARY_LOGIN.equals(account.login()));
  }

  private Mono<Account> add(String login, String secret, Role role) {
    return Mono.fromCallable(() -> credentials.hash(secret))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(hash -> accounts.insert(login, hash, role));
  }

  private Mono<Void> ensureAdmin() {
    return accounts
        .byLogin(PRIMARY_LOGIN)
        .switchIfEmpty(Mono.defer(() -> add(PRIMARY_LOGIN, password, Role.ADMIN)))
        .then();
  }

  public Mono<Dto.Account> find(long id) {
    return accounts
        .byId(id)
        .map(this::dto)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
  }

  public Mono<Dto.Account> login(Dto.Credentials input) {
    return ensureAdmin()
        .then(accounts.byLogin(credentials.normalize(input.login())))
        .defaultIfEmpty(new Account(0, "", null, Role.VISITOR))
        .publishOn(Schedulers.boundedElastic())
        .filter(a -> credentials.matches(input.password(), a.hash()))
        .map(this::dto)
        .switchIfEmpty(
            Mono.error(
                new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Неверный логин или пароль.")));
  }

  public Mono<Dto.Account> register(Dto.Credentials input) {
    return peer.get("outfit-service", "/internal/v1/settings", 0, Dto.Settings.class)
        .filter(Dto.Settings::registration)
        .switchIfEmpty(
            Mono.error(
                new ResponseStatusException(
                    HttpStatus.CONFLICT, "Регистрация закрыта. Обратитесь к администратору.")))
        .flatMap(s -> create(input));
  }

  public Mono<Dto.Account> create(Dto.Credentials input) {
    var login = credentials.normalize(input.login());
    if (!NAME.matcher(login).matches()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Логин от %d до %d символов. Используйте буквы, цифры, точку, дефис или подчёркивание."
              .formatted(Limits.LOGIN_MIN, Limits.LOGIN_MAX));
    }

    return ensureAdmin()
        .then(add(login, input.password(), Role.VISITOR))
        .map(this::dto)
        .switchIfEmpty(
            Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Этот логин уже занят.")));
  }

  public Mono<List<Dto.Account>> list() {
    return accounts.list().map(this::dto).collectList();
  }

  public Mono<Dto.Account> role(long owner, long id, Role role) {
    return accounts
        .byId(id)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)))
        .flatMap(
            account -> {
              if (owner == id || PRIMARY_LOGIN.equals(account.login())) {
                return Mono.error(
                    new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Нельзя менять свою роль или роль основного администратора."));
              }
              return accounts.role(id, role).map(this::dto);
            });
  }
}
