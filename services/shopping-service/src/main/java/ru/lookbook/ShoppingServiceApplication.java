package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Точка запуска shopping-service. */
@SpringBootApplication
@EnableScheduling
public class ShoppingServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(ShoppingServiceApplication.class, args);
  }
}
