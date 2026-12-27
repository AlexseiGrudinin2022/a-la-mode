package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Запускает сервер гардероба и подключает компоненты Spring. */
@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class WardrobeApplication {
  /** Инициализирует приложение с параметрами командной строки. */
  public static void main(String[] args) {
    SpringApplication.run(WardrobeApplication.class, args);
  }
}
