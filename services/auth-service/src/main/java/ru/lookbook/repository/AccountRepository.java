package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.entity.Account;

/** Запросы к собственной схеме учётных записей. */
@Repository
@RequiredArgsConstructor
public class AccountRepository {
  private final DatabaseClient db;

  private Account map(final io.r2dbc.spi.Readable row) {
    return new Account(
        row.get("id", Long.class),
        row.get("login", String.class),
        row.get("password_hash", String.class),
        Role.valueOf(row.get("role", String.class)));
  }

  public Mono<Account> byId(final long id) {
    return db.sql("SELECT * FROM accounts WHERE id=:id").bind("id", id).map(this::map).one();
  }

  public Mono<Account> byLogin(final String name) {
    return db.sql("SELECT * FROM accounts WHERE login=:login")
        .bind("login", name)
        .map(this::map)
        .one();
  }

  public Flux<Account> list() {
    return db.sql("SELECT * FROM accounts ORDER BY id").map(this::map).all();
  }

  public Mono<Account> insert(final String name, final String hash, final Role role) {
    return db.sql(
            """
              INSERT INTO accounts(login,password_hash,role) VALUES(:login,:hash,:role)
              ON CONFLICT(login) DO NOTHING RETURNING *
            """)
        .bind("login", name)
        .bind("hash", hash)
        .bind("role", role.name())
        .map(this::map)
        .one();
  }

  public Mono<Account> role(final long id, final Role role) {
    return db.sql("UPDATE accounts SET role=:role WHERE id=:id RETURNING *")
        .bind("id", id)
        .bind("role", role.name())
        .map(this::map)
        .one();
  }
}
