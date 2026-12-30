package ru.lookbook.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.AppSettings;

/** Сравнение ревизии и запись всех справочников за одну операцию PostgreSQL. */
@Repository
@RequiredArgsConstructor
public class SettingsRepository {
  private final DatabaseClient db;

  public Mono<AppSettings> current() {
    return db.sql("SELECT * FROM settings WHERE id=1")
        .map(r -> new AppSettings(r.get("revision", Long.class), r.get("payload", String.class)))
        .one();
  }

  public Mono<Boolean> update(final long revision, final String payload) {
    return db.sql("UPDATE settings SET revision=revision+1,payload=:p WHERE id=1 AND revision=:r")
        .bind("r", revision)
        .bind("p", payload)
        .fetch()
        .rowsUpdated()
        .map(n -> n == 1);
  }
}
