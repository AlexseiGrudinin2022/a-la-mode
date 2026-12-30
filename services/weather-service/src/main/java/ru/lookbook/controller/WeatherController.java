package ru.lookbook.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.contract.weather.api.WeatherApi;
import ru.contract.weather.model.Weather;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model;
import ru.lookbook.service.ConnectionService;
import ru.lookbook.service.WeatherService;

/** Передаёт клиенту температуру по месту и состояние внешнего соединения. */
@RequiredArgsConstructor
@RestController
public class WeatherController implements WeatherApi {
  private final com.fasterxml.jackson.databind.ObjectMapper json;
  private final WeatherService service;
  private final ConnectionService connection;
  private final ApiMapper mapper;

  /** Принимает координаты или название города для расчёта погоды. */
  @PostMapping("/api/weather")
  public Mono<Model.Weather> current(@Valid @RequestBody Model.City input) {
    return Mono.fromCallable(() -> service.current(mapper.input(input)))
        .subscribeOn(Schedulers.boundedElastic())
        .map(mapper::model);
  }

  /** Показывает доступность внешней сети. */
  @GetMapping("/api/connection")
  public Mono<Model.Connection> status() {
    return Mono.fromCallable(() -> connection.status())
        .subscribeOn(Schedulers.boundedElastic())
        .map(mapper::model);
  }

  @Override
  public Mono<Weather> normal(String city, ServerWebExchange exchange) {
    return Mono.fromCallable(() -> json.convertValue(service.normal(city), Weather.class))
        .subscribeOn(Schedulers.boundedElastic());
  }

  @GetMapping("/internal/v1/configured")
  public Mono<Boolean> configured() {
    return Mono.just(service.configured());
  }
}
