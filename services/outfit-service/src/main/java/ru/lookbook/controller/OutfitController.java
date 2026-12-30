package ru.lookbook.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Look;
import ru.lookbook.model.Model.Plan;
import ru.lookbook.model.Model.Save;
import ru.lookbook.service.CollageService;
import ru.lookbook.service.OutfitService;
import ru.platform.Identity;

/** Обрабатывает запросы подбора и сохранения образов. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class OutfitController {
  private final OutfitService outfits;
  private final CollageService collages;
  private final ApiMapper mapper;

  /** Возвращает коллаж из выбранных вещей в формате PNG. */
  @GetMapping(value = "/collages", produces = MediaType.IMAGE_PNG_VALUE)
  public Mono<ResponseEntity<byte[]>> collage(@RequestParam final List<Long> items) {
    return Identity.ownerId()
        .flatMap(o -> collages.render(o, items))
        .map(
            image ->
                ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.IMAGE_PNG)
                    .body(image.data()));
  }

  /** Подбирает вещи для мероприятия и погоды. */
  @PostMapping("/suggestions")
  public Mono<Look> generate(@Valid @RequestBody final Plan input) {
    return Identity.ownerId()
        .flatMap(o -> outfits.generate(o, mapper.input(input)))
        .map(mapper::model);
  }

  /** Сохраняет состав выбранного образа. */
  @PostMapping("/looks")
  @ResponseStatus(HttpStatus.CREATED)
  public Mono<Look> save(@Valid @RequestBody final Save input) {
    return Identity.ownerId().flatMap(o -> outfits.save(o, mapper.input(input))).map(mapper::model);
  }

  /** Возвращает образы в выбранном режиме гардероба. */
  @GetMapping("/looks")
  public Flux<Look> list(@RequestParam final boolean demo) {
    return Identity.ownerId().flatMapMany(o -> outfits.saved(o, demo)).map(mapper::model);
  }

  /** Удаляет сохранённый образ текущего пользователя. */
  @DeleteMapping("/looks/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public Mono<Void> delete(@PathVariable final long id) {
    return Identity.ownerId().flatMap(o -> outfits.delete(o, id));
  }
}
