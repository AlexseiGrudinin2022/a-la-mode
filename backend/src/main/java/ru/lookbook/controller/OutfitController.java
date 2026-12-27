package ru.lookbook.controller;

import jakarta.validation.Valid;
import java.io.IOException;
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
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Look;
import ru.lookbook.model.Model.Plan;
import ru.lookbook.model.Model.Save;
import ru.lookbook.service.CollageService;
import ru.lookbook.service.OutfitService;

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
  public ResponseEntity<byte[]> collage(@RequestParam List<Long> items) throws IOException {
    var image = collages.render(items);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.IMAGE_PNG)
        .body(image.data());
  }

  /** Подбирает вещи для мероприятия и погоды. */
  @PostMapping("/suggestions")
  public Look generate(@Valid @RequestBody Plan input) {
    return mapper.model(outfits.generate(mapper.input(input)));
  }

  /** Сохраняет состав выбранного образа. */
  @PostMapping("/looks")
  @ResponseStatus(HttpStatus.CREATED)
  public Look save(@Valid @RequestBody Save input) {
    return mapper.model(outfits.save(mapper.input(input)));
  }

  /** Возвращает образы в выбранном режиме гардероба. */
  @GetMapping("/looks")
  public List<Look> list(@RequestParam boolean demo) {
    return outfits.saved(demo).stream().map(mapper::model).toList();
  }

  /** Удаляет сохранённый образ текущего пользователя. */
  @DeleteMapping("/looks/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id) {
    outfits.delete(id);
  }
}
