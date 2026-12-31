package ru.lookbook.entity;

import java.time.LocalDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

/** Число запросов к магазину за календарный день. */
@Table("market_usage")
public record MarketUsage(@Id @Embedded.Nullable Key id, int requests) {

  /** Счётчик доступен всем экземплярам приложения. */
  public record Key(String source, LocalDate day) {}
}
