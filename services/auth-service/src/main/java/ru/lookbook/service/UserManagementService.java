package ru.lookbook.service;

import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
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
  private final AdminSettings admin;

  private Dto.Account dto(final Account.Profile account) {
    return new Dto.Account(
        account.id(), account.login(), account.role(), PRIMARY_LOGIN.equals(account.login()));
  }

  private Mono<Account> add(final String login, final String secret, final Role role) {
    return Mono.fromCallable(() -> credentials.hash(secret))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(hash -> accounts.save(new Account(0L, login, hash, role)))
        .onErrorResume(DuplicateKeyException.class, duplicate -> Mono.empty());
  }

  private Mono<Void> ensureAdmin() {
    return accounts
        .existsByLogin(PRIMARY_LOGIN)
        .flatMap(exists -> exists ? Mono.empty() : add(PRIMARY_LOGIN, admin.password(), Role.ADMIN).then());
  }

  public Mono<Dto.Account> find(final long id) {
    return accounts
        .findProfileById(id)
        .map(this::dto)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
  }

  public Mono<Dto.Account> login(final Dto.Credentials input) {
    final String login = credentials.normalize(input.login());
    final var account = accounts.findByLogin(login);
    // Два одновременных первых входа используют победившую запись, созданную под UNIQUE(login).
    final var candidate = PRIMARY_LOGIN.equals(login)
        ? account.switchIfEmpty(Mono.defer(() -> add(login, admin.password(), Role.ADMIN)).switchIfEmpty(account))
        : account;
    return candidate
        .defaultIfEmpty(new Account(0, "", null, Role.VISITOR))
        .publishOn(Schedulers.boundedElastic())
        .filter(a -> credentials.matches(input.password(), a.hash()))
        .map(Account::profile)
        .map(this::dto)
        .switchIfEmpty(
            Mono.error(
                new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Неверный логин или пароль.")));
  }

  public Mono<Dto.Account> register(final Dto.Credentials input) {
    return peer.get("outfit-service", "/internal/v1/settings", 0, Dto.Settings.class)
        .filter(Dto.Settings::registration)
        .switchIfEmpty(
            Mono.error(
                new ResponseStatusException(
                    HttpStatus.CONFLICT, "Регистрация закрыта. Обратитесь к администратору.")))
        .flatMap(s -> create(input));
  }

  public Mono<Dto.Account> create(final Dto.Credentials input) {
    final var login = credentials.normalize(input.login());
    if (!NAME.matcher(login).matches()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Логин от %d до %d символов. Используйте буквы, цифры, точку, дефис или подчёркивание."
              .formatted(Limits.LOGIN_MIN, Limits.LOGIN_MAX));
    }

    return ensureAdmin()
        .then(add(login, input.password(), Role.VISITOR))
        .map(Account::profile)
        .map(this::dto)
        .switchIfEmpty(
            Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Этот логин уже занят.")));
  }

  public Flux<Dto.Account> list() {
    return accounts.findAllByOrderByIdAsc().map(this::dto);
  }

  public Mono<Dto.Account> role(final long owner, final long id, final Role role) {
    return accounts
        .findById(id)
        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)))
        .flatMap(
            account -> {
              if (owner == id || PRIMARY_LOGIN.equals(account.login())) {
                return Mono.error(
                    new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Нельзя менять свою роль или роль основного администратора."));
              }
              return accounts.save(account.withRole(role)).map(Account::profile).map(this::dto);
            });
  }
}
