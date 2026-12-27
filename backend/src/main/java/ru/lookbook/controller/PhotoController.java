package ru.lookbook.controller;

import ai.onnxruntime.OrtException;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Preview;
import ru.lookbook.model.Model.Revision;
import ru.lookbook.service.PhotoHistoryService;
import ru.lookbook.service.PhotoService;
import ru.lookbook.service.PhotoViewService;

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
  public Preview preview(@RequestPart MultipartFile file) throws IOException, OrtException {
    return mapper.model(photos.analyze(file));
  }

  /** Разбирает фотографию на отдельные черновики для проверки пользователем. */
  @PostMapping(value = "/previews/split", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public List<Preview> split(@RequestPart MultipartFile file) throws IOException, OrtException {
    return photos.split(file).stream().map(mapper::model).toList();
  }

  /** Принимает результат ручной очистки снимка. */
  @PostMapping(value = "/previews/retouch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public Preview retouch(@RequestPart MultipartFile file) throws IOException, OrtException {
    return mapper.model(photos.retouch(file));
  }

  /** Отдаёт фотографию вещи в запрошенном виде. */
  @GetMapping("/photos/{id}")
  public ResponseEntity<byte[]> image(
      @PathVariable UUID id, @RequestParam(defaultValue = "PHOTO") Presentation view)
      throws IOException {
    return binary(views.view(id, view));
  }

  /** Список версий постоянного снимка без внутренних адресов файлов. */
  @GetMapping("/photos/{id}/versions")
  public List<Revision> revisions(@PathVariable UUID id) {
    return history.list(id).stream().map(mapper::model).toList();
  }

  /** Возвращает изображение выбранной редакции только её владельцу. */
  @GetMapping("/photos/{id}/versions/{number}")
  public ResponseEntity<byte[]> revision(@PathVariable UUID id, @PathVariable int number) {
    return binary(history.image(id, number));
  }

  /** Показывает вариант оформления до сохранения вещи. */
  @GetMapping("/previews/{id}/image")
  public ResponseEntity<byte[]> previewImage(@PathVariable UUID id, @RequestParam Presentation view)
      throws IOException {
    return binary(views.draftView(id, view));
  }

  /** Устанавливает тип содержимого и правила кэширования изображения. */
  private ResponseEntity<byte[]> binary(Dto.Image image) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(image.mediaType()))
        .body(image.data());
  }
}
