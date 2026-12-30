package ru.lookbook.controller;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.wardrobe.model.Page;
import ru.lookbook.dto.Dto;
import ru.lookbook.service.WardrobeService;
import ru.platform.Identity;

/** Обслуживает подбор комплектов и пакетное чтение коллажа. */
@RestController
@RequiredArgsConstructor
public class InventoryController implements ru.contract.wardrobe.api.WardrobeApi {
  private final WardrobeService service;
  private final com.fasterxml.jackson.databind.ObjectMapper json;

  @Override
  public Mono<Page> wardrobe(final Boolean demo, final ServerWebExchange exchange) {
    return Identity.ownerId()
        .flatMap(o -> service.list(o, demo, 0, 0))
        .map(p -> json.convertValue(p, Page.class));
  }

  @PostMapping("/internal/v1/selected")
  public Mono<List<Dto.Item>> selected(@RequestBody final List<Long> items) {
    return Identity.ownerId().flatMap(o -> service.selected(o, items));
  }
}
