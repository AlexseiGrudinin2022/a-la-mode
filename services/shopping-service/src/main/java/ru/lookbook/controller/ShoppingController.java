package ru.lookbook.controller;

import jakarta.validation.Valid;
import java.util.List;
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
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Order;
import ru.lookbook.model.Model.Purchase;
import ru.lookbook.service.ShoppingService;
import ru.platform.Identity;

/** Управляет личным списком покупок. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE + "/purchases")
public class ShoppingController {
  private final ShoppingService shopping;
  private final ApiMapper mapper;

  /** Возвращает покупки в выбранном режиме гардероба. */
  @GetMapping
  public Mono<List<Purchase>> list(@RequestParam boolean demo) {
    return Identity.ownerId()
        .flatMap(o -> shopping.list(o, demo))
        .map(list -> list.stream().map(mapper::model).toList());
  }

  /** Добавляет товар или меняет отметку о покупке. */
  @PutMapping
  public Mono<Purchase> put(@Valid @RequestBody Order input) {
    return Identity.ownerId().flatMap(o -> shopping.put(o, mapper.input(input))).map(mapper::model);
  }

  /** Удаляет выбранный товар из списка. */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public Mono<Void> delete(@PathVariable long id) {
    return Identity.ownerId().flatMap(o -> shopping.delete(o, id));
  }
}
