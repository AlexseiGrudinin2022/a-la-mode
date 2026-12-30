package ru.platform;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Размер выдачи outbox, аренда при отправке и пределы повторной доставки. */
@ConfigurationProperties("platform.event")
public record JournalSettings(
    @DefaultValue("16") int batchSize,
    @DefaultValue("60s") Duration lease,
    @DefaultValue("12") int maxAttempts,
    @DefaultValue("5m") Duration maxBackoff) {
  public JournalSettings {
    if (batchSize < 1 || maxAttempts < 1 || lease.toMillis() < 1 || maxBackoff.toSeconds() < 1) {
      throw new IllegalArgumentException("Параметры доставки событий должны быть положительными");
    }
  }
}
