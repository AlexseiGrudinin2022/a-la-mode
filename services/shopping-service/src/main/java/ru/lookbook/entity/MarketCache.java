package ru.lookbook.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

/** Публичная выдача с ограниченным сроком хранения. */
@Table("market_cache")
public record MarketCache(@Id @Embedded.Nullable Key id, String payload, Instant checkedAt, Instant expiresAt) {

  /** Одинаковые поисковые фразы у разных магазинов имеют отдельный кеш. */
  public record Key(String source, String query) {}

  /** При чтении достаточно содержимого выдачи и времени проверки. */
  public record Entry(String payload, Instant checkedAt) {}
}
