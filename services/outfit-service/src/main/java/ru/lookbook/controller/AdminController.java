package ru.lookbook.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model;
import ru.lookbook.service.SettingsService;

/** Предоставляет администратору доступ к общим настройкам. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE + ApiPaths.ADMIN + "/settings")
public class AdminController {
  private final SettingsService service;
  private final ApiMapper mapper;

  /** Возвращает текущие и исходные значения настроек. */
  @GetMapping
  public Mono<Model.Administration> settings() {
    return service.administration().map(mapper::model);
  }

  /** Принимает новую редакцию общих настроек. */
  @PutMapping
  public Mono<Model.Administration> change(@Valid @RequestBody final Model.Settings request) {
    return service.change(mapper.input(request)).map(mapper::model);
  }
}
