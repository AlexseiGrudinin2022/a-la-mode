package ru.lookbook.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.config.Limits;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Batch;
import ru.lookbook.model.Model.Config;
import ru.lookbook.model.Model.Edit;
import ru.lookbook.model.Model.Folders;
import ru.lookbook.model.Model.Item;
import ru.lookbook.model.Model.Page;
import ru.lookbook.service.CatalogConfigService;
import ru.lookbook.service.FolderService;
import ru.lookbook.service.WardrobeService;
import ru.platform.Identity;

/** Принимает изменения гардероба и выдаёт его содержимое. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class WardrobeController {
  private final WardrobeService wardrobe;
  private final CatalogConfigService config;
  private final FolderService folders;
  private final ApiMapper mapper;

  /** Отдаёт справочники и активные категории пользователя. */
  @GetMapping("/config")
  public Mono<Config> config() {
    return Identity.ownerId().flatMap(o -> config.config(o)).map(mapper::model);
  }

  /** Сохраняет настройки личных категорий. */
  @PutMapping("/categories")
  public Mono<Folders> change(@Valid @RequestBody final Folders input) {
    return Identity.ownerId()
        .flatMap(o -> folders.change(o, mapper.input(input)))
        .map(mapper::model);
  }

  /** Возвращает отфильтрованные карточки гардероба. */
  @GetMapping("/items")
  public Mono<Page> items(
      @RequestParam final boolean demo,
      @RequestParam(defaultValue = "0") final int page,
      @RequestParam(defaultValue = "" + Limits.PAGE_SIZE) final int size) {
    return Identity.ownerId().flatMap(o -> wardrobe.page(o, demo, page, size)).map(mapper::model);
  }

  /** Сохраняет выбранные черновики одной операцией. */
  @PostMapping("/items/batch")
  @ResponseStatus(HttpStatus.CREATED)
  public Mono<List<Item>> batch(@Valid @RequestBody final Batch input) {
    return Identity.ownerId()
        .flatMap(o -> wardrobe.createBatch(o, input.items().stream().map(mapper::input).toList()))
        .map(list -> list.stream().map(mapper::model).toList());
  }

  /** Создаёт карточку из проверенного черновика. */
  @PostMapping("/items")
  @ResponseStatus(HttpStatus.CREATED)
  public Mono<Item> create(@Valid @RequestBody final Edit input) {
    return Identity.ownerId()
        .flatMap(o -> wardrobe.create(o, mapper.input(input)))
        .map(mapper::model);
  }

  /** Изменяет свойства и оформление вещи. */
  @PutMapping("/items/{id}")
  public Mono<Item> update(@PathVariable final long id, @Valid @RequestBody final Edit input) {
    return Identity.ownerId()
        .flatMap(o -> wardrobe.update(o, id, mapper.input(input)))
        .map(mapper::model);
  }

  /** Устанавливает отметку избранного. */
  @PutMapping("/items/{id}/favorite")
  public Mono<Item> favorite(@PathVariable final long id, @RequestParam final boolean value) {
    return Identity.ownerId().flatMap(o -> wardrobe.favorite(o, id, value)).map(mapper::model);
  }

  /** Удаляет вещь и связанные с ней данные. */
  @DeleteMapping("/items/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public Mono<Void> delete(@PathVariable final long id) {
    return Identity.ownerId().flatMap(o -> wardrobe.delete(o, id));
  }
}
