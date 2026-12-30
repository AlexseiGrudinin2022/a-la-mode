package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.outfit.model.Settings;
import ru.lookbook.service.SettingsService;

/** Действующая единая ревизия для внутренних потребителей. */
@RestController
@RequiredArgsConstructor
public class SettingsContract implements ru.contract.outfit.api.OutfitApi {
  private final SettingsService settings;
  private final com.fasterxml.jackson.databind.ObjectMapper mapper;

  @Override
  public Mono<Settings> settings(final ServerWebExchange exchange) {
    return settings.current().map(value -> mapper.convertValue(value, Settings.class));
  }
}
