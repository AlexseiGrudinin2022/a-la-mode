package ru.lookbook;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Точка запуска marketplace-service. */
@SpringBootApplication
public class MarketplaceServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(MarketplaceServiceApplication.class, args);
  }

  /** Единое время проверки свежести каталога и разрешения повторных запросов. */
  @Bean
  Clock catalogClock() {
    return Clock.systemUTC();
  }
}
