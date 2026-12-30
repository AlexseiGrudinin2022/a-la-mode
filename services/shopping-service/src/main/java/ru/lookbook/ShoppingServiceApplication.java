package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска shopping-service. */
@SpringBootApplication
public class ShoppingServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(ShoppingServiceApplication.class, args);
  }
}
