package ru.lookbook.service;

import ai.onnxruntime.OrtException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.service.FlatTemplateService.Shape;
import ru.lookbook.service.PhotoRenderingService.Result;

/** Выбирает сценарий обработки и создаёт независимые черновики для каждой загрузки. */
@Service
@RequiredArgsConstructor
@Slf4j
public class PhotoService {
  private static final int MIN_SIDE = 64, MAX_PIXELS = 16_000_000, DECODE_SIDE = 1200;
  private final DraftService drafts;
  private final PhotoAnalysisService analysis;
  private final PhotoRenderingService render;
  private final PhotoRecipeStore recipes;
  private final FlatTemplateService templates;

  /** Обрабатывает вручную выбранный фрагмент снимка. */
  public synchronized Dto.Preview analyze(MultipartFile file) throws IOException, OrtException {
    return process(file, Mode.SINGLE).getFirst();
  }

  /** Отделяет одежду на человеке или предметы на плоском фоне. */
  public synchronized List<Dto.Preview> split(MultipartFile file) throws IOException, OrtException {
    return process(file, Mode.SPLIT);
  }

  /** Обрабатывает результат работы ластиком без повторной сегментации. */
  public synchronized Dto.Preview retouch(MultipartFile file) throws IOException, OrtException {
    return process(file, Mode.RETOUCH).getFirst();
  }

  /** Сначала строит весь набор изображений, затем выдаёт новые идентификаторы для редактора. */
  private List<Dto.Preview> process(MultipartFile file, Mode mode) throws IOException, OrtException {
    var image = decode(file);
    var fingerprint = recipes.fingerprint(image, mode);
    var results = resolve(image, fingerprint, mode);
    var previews = new ArrayList<Dto.Preview>();
    for (var item : results) {
      previews.add(store(item));
    }
    return previews;
  }

  /** Отказ необязательного хранилища сценариев не прерывает распознавание. */
  private List<Result> resolve(BufferedImage image, String fingerprint, Mode mode) throws OrtException {
    try {
      var exact = recipes.exact(fingerprint);
      if (exact != null) {
        var recipe = recipes.load(exact, mode);
        var results = recipe.steps().stream().map(step -> render.execute(image, step)).toList();
        log.debug("Повторная обработка по точному сценарию");
        return results;
      }
    } catch (IOException | RuntimeException error) {
      log.warn("Сценарий недоступен, запускаем распознавание ({})", error.getClass().getSimpleName());
      return recognize(image, fingerprint, mode, mode == Mode.SPLIT ? templates.measure(image) : null);
    }
    var shape = mode == Mode.SPLIT ? templates.measure(image) : null;
    if (shape != null) {
      try {
        var matched = templates.match(shape, recipes.templates());
        if (matched != null) {
          var steps = recipes.load(matched, mode).steps();
          if (steps.size() == 1 && matched.getKind() == steps.getFirst().kind()) {
            var result = templates.apply(image, shape, steps.getFirst());
            log.debug("Обработка по контуру новой вещи");
            return List.of(result);
          }
        }
      } catch (IOException | RuntimeException error) {
        log.warn("Шаблон недоступен ({})", error.getClass().getSimpleName());
      }
    }
    return recognize(image, fingerprint, mode, shape);
  }

  /** Только прямой результат моделей может стать образцом для новых снимков. */
  private List<Result> recognize(BufferedImage image, String fingerprint, Mode mode, Shape shape)
      throws OrtException {
    var results = analysis.analyze(image, mode);
    if (!results.isEmpty()) {
      try {
        var steps = results.stream().map(Result::step).toList();
        var recipe = new PhotoRecipe(PhotoRecipe.VERSION, fingerprint, mode, steps);
        recipes.save(recipe, templates.signature(shape, results));
      } catch (IOException | RuntimeException error) {
        log.warn("Не удалось сохранить сценарий ({})", error.getClass().getSimpleName());
      }
    }
    return results;
  }

  /** Кодирует результат и привязывает новый черновик к текущей сессии. */
  private Dto.Preview store(Result item) throws IOException {
    var buffer = new ByteArrayOutputStream();
    if (!ImageIO.write(item.picture(), "jpg", buffer) || buffer.size() == 0) {
      throw new IOException("Не удалось закодировать черновик");
    }
    var id = UUID.randomUUID();
    var data = buffer.toByteArray();
    drafts.put(id, data);
    return new Dto.Preview(
        id, Base64.getEncoder().encodeToString(data), item.step().kind(), item.step().color(), item.projection());
  }

  /** Проверяет формат и габариты до декодирования, уменьшая крупные снимки. */
  private BufferedImage decode(MultipartFile file) throws IOException {
    try (var input = file.getInputStream();
        var stream = new MemoryCacheImageInputStream(input)) {
      var readers = ImageIO.getImageReaders(stream);
      if (readers.hasNext()) {
        var reader = readers.next();
        try {
          reader.setInput(stream);
          int w = reader.getWidth(0), h = reader.getHeight(0);
          if (Math.min(w, h) >= MIN_SIDE
              && (long) w * h <= MAX_PIXELS
              && List.of("JPEG", "PNG").contains(reader.getFormatName().toUpperCase(Locale.ROOT))) {
            var param = reader.getDefaultReadParam();
            int step = Math.max(1, Math.max(w, h) / DECODE_SIDE);
            param.setSourceSubsampling(step, step, 0, 0);
            return reader.read(0, param);
          }
        } finally {
          reader.dispose();
        }
      }
    } catch (javax.imageio.IIOException ignored) {
      // Скрываем детали ошибки декодирования от клиента.
    }
    throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Нужен снимок JPEG или PNG, от %d пикселей до %d Мп."
            .formatted(MIN_SIDE, MAX_PIXELS / 1_000_000));
  }
}
