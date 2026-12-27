package ru.lookbook.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model;
import ru.lookbook.service.ConnectionService;
import ru.lookbook.service.WeatherService;

/** Передаёт клиенту температуру по месту и состояние внешнего соединения. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class WeatherController {
  private final WeatherService service;
  private final ConnectionService connection;
  private final ApiMapper mapper;

  /** Принимает координаты или название города для расчёта погоды. */
  @PostMapping("/weather")
  public Model.Weather current(@Valid @RequestBody Model.City input) {
    return mapper.model(service.current(mapper.input(input)));
  }

  /** Показывает доступность внешней сети. */
  @GetMapping("/connection")
  public Model.Connection status() {
    return mapper.model(connection.status());
  }
}
