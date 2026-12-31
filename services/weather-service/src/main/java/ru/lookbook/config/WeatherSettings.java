package ru.lookbook.config;

import java.net.URI;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** Адреса и ограничения внешних источников. Ключ Яндекса хранится только в его клиенте. */
@Getter
@Setter
@ConfigurationProperties("weather")
public class WeatherSettings {
  private URI apiUrl;
  private URI pageUrl;
  private URI backupUrl;
  private boolean backupEnabled = true;
  private Duration requestTimeout = Duration.ofSeconds(5);
  private Duration probeTimeout = Duration.ofSeconds(2);
  private Duration onlineTtl = Duration.ofMinutes(1);
  private Duration offlineTtl = Duration.ofSeconds(12);
  private Duration retryDelay = Duration.ofSeconds(30);
  private DataSize maxHeader = DataSize.ofKilobytes(64);
  private DataSize maxResponse = DataSize.ofMegabytes(3);
  private int concurrency = 4;
  private int cacheEntries = 256;
}
