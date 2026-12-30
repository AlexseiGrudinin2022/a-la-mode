package ru.platform;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** Сетевые параметры общие для всех внутренних HTTP-клиентов. */
@Getter
@Setter
@ConfigurationProperties("platform.web")
public class PeerSettings {
  private Duration connectTimeout = Duration.ofMillis(2500);
  private Duration responseTimeout = Duration.ofSeconds(80);
  private Duration requestTimeout = Duration.ofSeconds(85);
  private Duration dnsTtl = Duration.ofSeconds(1);
  private DataSize maxResponse = DataSize.ofMegabytes(40);
}
