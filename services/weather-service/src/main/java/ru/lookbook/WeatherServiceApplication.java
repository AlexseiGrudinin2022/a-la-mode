package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Точка запуска weather-service. */
@SpringBootApplication
public class WeatherServiceApplication {
  @org.springframework.context.annotation.Bean
  java.time.Clock weatherClock() {
    return java.time.Clock.systemUTC();
  }

  public static void main(String[] args) {
    SpringApplication.run(WeatherServiceApplication.class, args);
  }
}
