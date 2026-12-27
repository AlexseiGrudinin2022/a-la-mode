package ru.lookbook;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Запускает сервер гардероба и подключает компоненты Spring. */
@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class WardrobeApplication {
  /** Общие часы для времени наблюдения и обновления погоды в местном часовом поясе. */
  @Bean
  Clock weatherClock() {
    return Clock.systemUTC();
  }

  /** Инициализирует приложение с параметрами командной строки. */
  public static void main(String[] args) {
    SpringApplication.run(WardrobeApplication.class, args);
  }
}
