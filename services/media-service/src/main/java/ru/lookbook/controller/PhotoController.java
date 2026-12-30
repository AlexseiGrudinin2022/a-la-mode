package ru.lookbook.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Preview;
import ru.lookbook.model.Model.Revision;
import ru.lookbook.service.PhotoHistoryService;
import ru.lookbook.service.PhotoService;
import ru.lookbook.service.PhotoViewService;
import ru.platform.Identity;
import ru.platform.Uploads;

/** Изолирует загрузку, выдачу изображений и просмотр истории от управления карточками гардероба. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class PhotoController {
  private final PhotoService photos;
  private final PhotoHistoryService history;
  private final PhotoViewService views;
  private final ApiMapper mapper;

  /** Создаёт черновик одной вещи. */
  @PostMapping(value = "/previews", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public Mono<Preview> preview(@RequestPart FilePart file) {
    return Identity.ownerId()
        .flatMap(o -> Uploads.bytes(file).flatMap(bytes -> photos.process(o, bytes, Mode.SINGLE)))
        .map(list -> mapper.model(list.getFirst()));
  }

  /** Разбирает фотографию на отдельные черновики для проверки пользователем. */
  @PostMapping(value = "/previews/split", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public Mono<List<Preview>> split(@RequestPart FilePart file) {
    return Identity.ownerId()
        .flatMap(o -> Uploads.bytes(file).flatMap(bytes -> photos.process(o, bytes, Mode.SPLIT)))
        .map(list -> list.stream().map(mapper::model).toList());
  }

  /** Принимает результат ручной очистки снимка. */
  @PostMapping(value = "/previews/retouch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public Mono<Preview> retouch(@RequestPart FilePart file) {
    return Identity.ownerId()
        .flatMap(o -> Uploads.bytes(file).flatMap(bytes -> photos.process(o, bytes, Mode.RETOUCH)))
        .map(list -> mapper.model(list.getFirst()));
  }

  /** Отдаёт фотографию вещи в запрошенном виде. */
  @GetMapping("/photos/{id}")
  public Mono<ResponseEntity<byte[]>> image(
      @PathVariable UUID id, @RequestParam(defaultValue = "PHOTO") Presentation view) {
    return Identity.ownerId().flatMap(o -> views.view(o, id, view)).map(this::binary);
  }

  /** Список версий постоянного снимка без внутренних адресов файлов. */
  @GetMapping("/photos/{id}/versions")
  public Mono<List<Revision>> revisions(@PathVariable UUID id) {
    return Identity.ownerId()
        .flatMap(o -> history.list(o, id))
        .map(list -> list.stream().map(mapper::model).toList());
  }

  /** Возвращает изображение выбранной редакции только её владельцу. */
  @GetMapping("/photos/{id}/versions/{number}")
  public Mono<ResponseEntity<byte[]>> revision(@PathVariable UUID id, @PathVariable int number) {
    return Identity.ownerId().flatMap(o -> history.image(o, id, number)).map(this::binary);
  }

  /** Показывает вариант оформления до сохранения вещи. */
  @GetMapping("/previews/{id}/image")
  public Mono<ResponseEntity<byte[]>> previewImage(
      @PathVariable UUID id, @RequestParam Presentation view) {
    return Identity.ownerId().flatMap(o -> views.draftView(o, id, view)).map(this::binary);
  }

  /** Устанавливает тип содержимого и правила кэширования изображения. */
  private ResponseEntity<byte[]> binary(Dto.Image image) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(image.mediaType()))
        .body(image.data());
  }
}
