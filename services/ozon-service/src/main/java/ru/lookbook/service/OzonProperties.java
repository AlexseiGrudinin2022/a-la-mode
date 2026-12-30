package ru.lookbook.service;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Адрес выгрузки и ключи задаёт только владелец сервера. */
@Getter
@Setter
@Component
@ConfigurationProperties("market")
class OzonProperties {
  private String feedUrl = "";
  private String apifyToken = "";
  private Duration feedMaxAge = Duration.ofHours(1);
  private Duration timeout = Duration.ofSeconds(6);
  private Duration productDelay = Duration.ofSeconds(1);
  private Duration rejectionPause = Duration.ofMinutes(1);
  private Duration apifyTimeout = Duration.ofSeconds(55);
}
