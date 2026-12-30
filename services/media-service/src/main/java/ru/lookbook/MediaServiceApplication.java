package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска media-service. */
@SpringBootApplication
public class MediaServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(MediaServiceApplication.class, args);
  }
}
