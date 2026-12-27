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
  public Config config() {
    return mapper.model(config.config());
  }

  /** Сохраняет настройки личных категорий. */
  @PutMapping("/categories")
  public Folders change(@Valid @RequestBody Folders input) {
    return mapper.model(folders.change(mapper.input(input)));
  }

  /** Возвращает отфильтрованные карточки гардероба. */
  @GetMapping("/items")
  public Page items(
      @RequestParam boolean demo,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + Limits.PAGE_SIZE) int size) {
    return mapper.model(wardrobe.page(demo, page, size));
  }

  /** Сохраняет выбранные черновики одной операцией. */
  @PostMapping("/items/batch")
  @ResponseStatus(HttpStatus.CREATED)
  public List<Item> batch(@Valid @RequestBody Batch input) {
    return wardrobe.createBatch(input.items().stream().map(mapper::input).toList()).stream()
        .map(mapper::model)
        .toList();
  }

  /** Создаёт карточку из проверенного черновика. */
  @PostMapping("/items")
  @ResponseStatus(HttpStatus.CREATED)
  public Item create(@Valid @RequestBody Edit input) {
    return mapper.model(wardrobe.create(mapper.input(input)));
  }

  /** Изменяет свойства и оформление вещи. */
  @PutMapping("/items/{id}")
  public Item update(@PathVariable long id, @Valid @RequestBody Edit input) {
    return mapper.model(wardrobe.update(id, mapper.input(input)));
  }

  /** Устанавливает отметку избранного. */
  @PutMapping("/items/{id}/favorite")
  public Item favorite(@PathVariable long id, @RequestParam boolean value) {
    return mapper.model(wardrobe.favorite(id, value));
  }

  /** Удаляет вещь и связанные с ней данные. */
  @DeleteMapping("/items/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id) {
    wardrobe.delete(id);
  }
}
