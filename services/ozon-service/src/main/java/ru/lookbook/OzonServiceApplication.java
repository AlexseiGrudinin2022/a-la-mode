package ru.lookbook;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Точка запуска ozon-service. */
@SpringBootApplication
public class OzonServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(OzonServiceApplication.class, args);
  }

  /** Единое время проверки свежести каталога и разрешения повторных запросов. */
  @Bean
  Clock catalogClock() {
    return Clock.systemUTC();
  }
}
