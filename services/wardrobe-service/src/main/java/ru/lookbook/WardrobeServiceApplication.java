package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска wardrobe-service. */
@SpringBootApplication
public class WardrobeServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(WardrobeServiceApplication.class, args);
  }
}
