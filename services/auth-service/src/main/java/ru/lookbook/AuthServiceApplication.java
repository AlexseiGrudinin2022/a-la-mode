package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска auth-service. */
@org.springframework.boot.context.properties.ConfigurationPropertiesScan
@SpringBootApplication
public class AuthServiceApplication {
  public static void main(final String[] args) {
    SpringApplication.run(AuthServiceApplication.class, args);
  }
}
