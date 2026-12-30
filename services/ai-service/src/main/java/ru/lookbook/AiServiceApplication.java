package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска ai-service. */
@SpringBootApplication
public class AiServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(AiServiceApplication.class, args);
  }
}
