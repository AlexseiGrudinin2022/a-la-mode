package ru.lookbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import ru.lookbook.config.WeatherSettings;

/** Точка запуска weather-service. */
@SpringBootApplication
@EnableConfigurationProperties(WeatherSettings.class)
public class WeatherServiceApplication {
  @org.springframework.context.annotation.Bean
  java.time.Clock weatherClock() {
    return java.time.Clock.systemUTC();
  }

  /** У внешних запросов нет токенов внутренней сети или автоматического перехода по редиректам. */
  @org.springframework.context.annotation.Bean
  public WebClient weatherClient(final WebClient.Builder builder, final WeatherSettings settings) {
    final var http =
        HttpClient.create()
            .compress(true)
            .httpResponseDecoder(
                spec -> spec.maxHeaderSize(Math.toIntExact(settings.getMaxHeader().toBytes())));
    return builder
        .clientConnector(new ReactorClientHttpConnector(http))
        .codecs(
            c ->
                c.defaultCodecs()
                    .maxInMemorySize(Math.toIntExact(settings.getMaxResponse().toBytes())))
        .build();
  }

  public static void main(final String[] args) {
    SpringApplication.run(WeatherServiceApplication.class, args);
  }
}
