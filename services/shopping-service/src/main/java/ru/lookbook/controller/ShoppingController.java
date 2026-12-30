package ru.lookbook.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Matches;
import ru.lookbook.model.Model.Order;
import ru.lookbook.model.Model.Purchase;
import ru.lookbook.service.MarketService;
import ru.lookbook.service.ShoppingService;
import ru.platform.Identity;

/** Управляет личным списком покупок. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE + "/purchases")
public class ShoppingController {
  private final ShoppingService shopping;
  private final ApiMapper mapper;
  private final MarketService market;

  /** Выполняет поиск при открытии рекомендации, не задерживая создание самого образа. */
  @GetMapping("/matches")
  public Mono<Matches> matches(
      @RequestParam final String product,
      @RequestParam(required = false) final Style style,
      @RequestParam(required = false) final Air air,
      @RequestParam(defaultValue = "Ozon") final String store) {
    return market.matches(product, style, air, store).map(mapper::model);
  }

  /** Возвращает покупки в выбранном режиме гардероба. */
  @GetMapping
  public Flux<Purchase> list(@RequestParam final boolean demo) {
    return Identity.ownerId().flatMapMany(o -> shopping.list(o, demo)).map(mapper::model);
  }

  /** Добавляет товар или меняет отметку о покупке. */
  @PutMapping
  public Mono<Purchase> put(@Valid @RequestBody final Order input) {
    return Identity.ownerId().flatMap(o -> shopping.put(o, mapper.input(input))).map(mapper::model);
  }

  /** Удаляет выбранный товар из списка. */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public Mono<Void> delete(@PathVariable final long id) {
    return Identity.ownerId().flatMap(o -> shopping.delete(o, id));
  }
}
