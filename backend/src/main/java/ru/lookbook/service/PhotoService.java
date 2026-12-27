package ru.lookbook.service;

import static ru.lookbook.service.ImageTensor.CARD_SIDE;
import static ru.lookbook.service.ImageTensor.infer;
import static ru.lookbook.service.ImageTensor.paper;
import static ru.lookbook.service.ImageTensor.scale;

import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto;

/**
 * Координирует обработку снимка и выдачу черновиков с ограничением одновременного расхода памяти.
 */
@Service
public class PhotoService {
  private static final int MIN_SIDE = 64, MAX_PIXELS = 16_000_000, DECODE_SIDE = 1200;
  private static final int CLASSIFIER_CANVAS = 300,
      MIN_CUTOUT = 350,
      OPAQUE = 220,
      SAMPLE_STRIDE = 5;
  private static final double CLASSIFIER_CONTENT = 266.0, PHOTO_FILL = .87, PERSON_MARGIN = -.008;
  private static final float MASK_CONTRAST = .15f;

  private static final String U2NETP_MODEL = ImageTensor.MODELS + "u2netp.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.485f, .456f, .406f};
  private static final float[] CHANNEL_STD = new float[] {.229f, .224f, .225f};

  private static final int MASK = 320;
  private static final int MIN_RETOUCH_SPAN = 8;
  private final OrtSession segmenter;
  private final ClassificationService classification;
  private final DraftService drafts;
  private final InstanceService instances;
  private final WornClothingService worn;

  /** Выделенное изображение и основной цвет вещи. */
  private record Cutout(BufferedImage picture, Color color) {}

  public PhotoService(
      DraftService drafts,
      ClassificationService classification,
      InstanceService instances,
      WornClothingService worn)
      throws OrtException {
    this.classification = classification;
    this.drafts = drafts;
    this.worn = worn;
    this.instances = instances;
    segmenter = ImageTensor.openSession(U2NETP_MODEL);
  }

  /** Освобождает сеанс модели удаления фона. */
  @PreDestroy
  void close() throws OrtException {
    segmenter.close();
  }

  // Одновременно обрабатываем один большой снимок, чтобы ограничить расход памяти.
  /** Обрабатывает снимок одного предмета и определяет его категорию. */
  public synchronized Dto.Preview analyze(MultipartFile file) throws IOException, OrtException {
    var cutout = cut(decode(file));
    return store(cutout, classification.classify(cutout.picture, false));
  }

  /** Предмет до проверки на объединение в пару. */
  private record Candidate(InstanceService.Region region, Cutout image, Kind kind) {}

  /**
   * Отделяет одежду на человеке или предметы на плоском фоне и создаёт независимые черновики.
   *
   * @param file исходный снимок в формате JPEG или PNG
   * @return черновики для выбора и правки до сохранения вещей
   * @throws IOException при ошибке чтения или записи изображения
   * @throws OrtException при ошибке модели сегментации.
   */
  public synchronized List<Dto.Preview> split(MultipartFile file) throws IOException, OrtException {
    var original = decode(file);
    var body = worn.locate(original);
    if (body.person() || classification.personScore(original) > PERSON_MARGIN) {
      // Если на фото человек, исключаем общий поиск предметов даже при пустой маске одежды.
      // Так в список вещей не попадут руки, лицо и мебель.
      return fromPerson(original, body);
    }
    var frame = instances.detect(original);
    if (frame.regions().isEmpty()) {
      Cutout single = cut(original);
      var type = classification.classify(single.picture, true);
      return type == null ? List.of() : List.of(store(single, type));
    }
    return previewPairs(original, frame, findCandidates(original, frame));
  }

  /** Создаёт черновики только по разрешённым маскам одежды на человеке. */
  private List<Dto.Preview> fromPerson(BufferedImage original, WornClothingService.Body body)
      throws IOException, OrtException {
    var previews = new ArrayList<Dto.Preview>();
    for (var piece : worn.extract(original, body)) {
      var kind = piece.part().resolve(classification.classify(piece.image(), true));
      if (kind != null) {
        previews.add(
            store(
                new Cutout(piece.image(), foregroundColor(piece.image())),
                kind,
                piece.projection()));
      }
    }
    return previews;
  }

  /** Ищет предметы в порядке областей исходного кадра и объединяет мелкие аксессуары. */
  private Deque<Candidate> findCandidates(BufferedImage original, InstanceService.Frame frame)
      throws OrtException {
    Deque<Candidate> found = new ArrayDeque<>();
    Set<InstanceService.Region> processed = new HashSet<>();
    for (var region : frame.regions()) {
      if (!processed.add(region)) {
        continue;
      }
      var twin =
          frame.regions().stream()
              .filter(other -> !processed.contains(other) && smallPair(region, other, frame))
              .findFirst();
      if (twin.isPresent()) {
        var pair = (BitSet) region.pixels().clone();
        pair.or(twin.get().pixels());
        var combined = onWhite(frame.isolate(original, pair), Color.GREY);
        Kind kind = classification.classify(combined.picture, false);
        if (kind == Kind.BELT && region.height() > region.width() * 1.5) {
          kind = Kind.JEWELRY;
        }
        if (kind == Kind.JEWELRY || kind == Kind.GLASSES) {
          processed.add(twin.get());
          found.add(new Candidate(region, combined, kind));
          continue;
        }
      }
      var candidate = recognize(region, frame.isolate(original, region.pixels()));
      if (candidate != null) {
        found.addLast(candidate);
      }
    }
    return found;
  }

  /** Повторяет классификацию по исходной маске, если вырезка потеряла важные детали. */
  private Candidate recognize(InstanceService.Region region, BufferedImage isolated)
      throws OrtException {
    Cutout part;
    try {
      part = cut(isolated);
    } catch (ResponseStatusException ex) {
      if (ex.getStatusCode() != HttpStatus.UNPROCESSABLE_ENTITY) {
        throw ex;
      }
      part = onWhite(isolated, foregroundColor(isolated));
    }
    var type = classification.classify(part.picture, true);
    if (type == null) {
      // Повторное удаление фона может повредить тонкие бретели и светлые ткани.
      // В таком случае используем маску предмета с увеличенными полями.
      type = classification.classify(paddedForClassification(isolated), true);
      if (type != null) {
        part = onWhite(isolated, foregroundColor(isolated));
      }
    }
    return type == null ? null : new Candidate(region, part, type);
  }

  /** Объединяет совпадающие пары обуви и украшений до создания черновиков. */
  private List<Dto.Preview> previewPairs(
      BufferedImage original, InstanceService.Frame frame, Deque<Candidate> found)
      throws IOException {
    List<Dto.Preview> results = new ArrayList<>();
    while (!found.isEmpty()) {
      var first = found.removeFirst();
      var pair = found.stream().filter(b -> pair(first, b)).findFirst();
      if (pair.isPresent()) {
        var pixels = (BitSet) first.region.pixels().clone();
        pixels.or(pair.get().region.pixels());
        var combined = frame.isolate(original, pixels);
        results.add(store(onWhite(combined, first.image.color), first.kind));
        found.remove(pair.get());
      } else {
        results.add(store(first.image, first.kind));
      }
    }
    return results;
  }

  /** Проверяет взаимное расположение парных предметов одного типа. */
  private boolean pair(Candidate first, Candidate second) {
    if (first.kind != second.kind || first.image.color != second.image.color) {
      return false;
    }
    if (first.kind.group != Group.SHOES && first.kind != Kind.JEWELRY) {
      return false;
    }
    var a = first.region;
    var b = second.region;
    double ratio = (double) a.pixels().cardinality() / b.pixels().cardinality();
    return ratio > .22
        && ratio < 4.5
        && Math.abs(a.centerY() - b.centerY()) < Math.max(a.height(), b.height()) * .75
        && Math.abs(a.centerX() - b.centerX())
            < Math.max(a.width(), b.width()) * (first.kind == Kind.JEWELRY ? 3.5 : 1.55);
  }

  /** Распознаёт небольшую пару предметов по размерам и положению. */
  private boolean smallPair(
      InstanceService.Region a, InstanceService.Region b, InstanceService.Frame frame) {
    return a.width() < frame.w() * .13
        && a.height() < frame.h() * .18
        && Math.abs(a.centerX() - b.centerX()) < a.width() * 4
        && Math.abs(a.centerY() - b.centerY()) < a.height() * .22
        && Math.abs(a.height() - b.height()) < a.height() * .25
        && Math.abs(a.width() - b.width()) < a.width() * .4;
  }

  // После работы ластиком повторная сегментация не нужна.
  /** Создаёт новый черновик после ручного удаления фона без повторной сегментации. */
  public synchronized Dto.Preview retouch(MultipartFile file) throws IOException, OrtException {
    BufferedImage image = decode(file);
    int l = image.getWidth(), t = image.getHeight(), r = 0, b = 0;
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        int rgb = image.getRGB(x, y);
        if (!paper(rgb)) {
          l = Math.min(l, x);
          r = Math.max(r, x);
          t = Math.min(t, y);
          b = Math.max(b, y);
        }
      }
    }
    if (r - l < MIN_RETOUCH_SPAN || b - t < MIN_RETOUCH_SPAN) {
      throw unclear();
    }
    var part =
        image.getWidth() == CARD_SIDE && image.getHeight() == CARD_SIDE
            ? new Cutout(scale(image, CARD_SIDE, CARD_SIDE), foregroundColor(image))
            : onWhite(image.getSubimage(l, t, r - l + 1, b - t + 1), foregroundColor(image));
    return store(part, classification.classify(part.picture, false));
  }

  /** Оценивает цвет по пикселям переднего плана. */
  private Color foregroundColor(BufferedImage image) {
    var counts = new int[Color.values().length];
    for (int y = 0; y < image.getHeight(); y += 2) {
      for (int x = 0; x < image.getWidth(); x += 2) {
        int rgb = image.getRGB(x, y);
        if (!paper(rgb)) {
          counts[nearest(rgb).ordinal()]++;
        }
      }
    }
    return Collections.max(
        Arrays.asList(Color.values()), Comparator.comparingInt(c -> counts[c.ordinal()]));
  }

  /** Вписывает предмет в квадрат с полями для классификатора. */
  private BufferedImage paddedForClassification(BufferedImage image) {
    double ratio = CLASSIFIER_CONTENT / Math.max(image.getWidth(), image.getHeight());
    int w = Math.max(1, (int) (ratio * image.getWidth()));
    int h = Math.max(1, (int) (ratio * image.getHeight()));
    return centered(image, CLASSIFIER_CANVAS, w, h);
  }

  /** Помещает предмет на нейтральный фон без искажения пропорций. */
  private Cutout onWhite(BufferedImage input, Color color) {
    double ratio = CARD_SIDE * PHOTO_FILL / Math.max(input.getWidth(), input.getHeight());
    int w = Math.max(1, (int) Math.round(input.getWidth() * ratio));
    int h = Math.max(1, (int) Math.round(input.getHeight() * ratio));
    return new Cutout(centered(input, CARD_SIDE, w, h), color);
  }

  /** Центрирует предмет на белом холсте с полями для нужной модели или карточки. */
  private static BufferedImage centered(BufferedImage image, int side, int w, int h) {
    return ImageTensor.canvas(
        image, side, new Rectangle((side - w) / 2, (side - h) / 2, w, h), java.awt.Color.WHITE);
  }

  /** Сохраняет вырезанную вещь без привязки к исходным координатам. */
  private Dto.Preview store(Cutout cutout, Kind kind) throws IOException {
    return store(cutout, kind, null);
  }

  /** Кодирует снимок и сохраняет черновик с данными для ручной правки. */
  private Dto.Preview store(Cutout cutout, Kind kind, Dto.Projection projection)
      throws IOException {
    var buffer = new ByteArrayOutputStream();
    if (!ImageIO.write(cutout.picture, "jpg", buffer) || buffer.size() == 0) {
      throw unclear();
    }
    var id = UUID.randomUUID();
    var data = buffer.toByteArray();
    drafts.put(id, data);
    return new Dto.Preview(
        id, Base64.getEncoder().encodeToString(data), kind, cutout.color, projection);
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

  /** Строит маску, удаляет фон и оценивает основной цвет. */
  private Cutout cut(BufferedImage input) throws OrtException {
    float[][] mask =
        ((float[][][][]) infer(segmenter, input, MASK, CHANNEL_MEAN, CHANNEL_STD))[0][0];
    float min = 1, max = 0;
    for (float[] row : mask) {
      for (float alpha : row) {
        min = Math.min(min, alpha);
        max = Math.max(max, alpha);
      }
    }
    if (max - min < MASK_CONTRAST) {
      throw unclear();
    }
    var matte = new BufferedImage(MASK, MASK, BufferedImage.TYPE_INT_RGB);
    int x0 = MASK, y0 = MASK, x1 = 0, y1 = 0, count = 0;
    for (int y = 0; y < MASK; y++) {
      for (int x = 0; x < MASK; x++) {
        float a = Math.clamp(((mask[y][x] - min) / (max - min) - .12f) / .76f, 0f, 1f);
        matte.setRGB(x, y, Math.round(a * 255) * 0x010101);
        if (a > .4) {
          x0 = Math.min(x, x0);
          y0 = Math.min(y, y0);
          x1 = Math.max(x, x1);
          y1 = Math.max(y, y1);
          count++;
        }
      }
    }
    if (count < MIN_CUTOUT) {
      throw unclear();
    }
    int w = input.getWidth(), h = input.getHeight();
    var alpha = scale(matte, w, h);
    var pixels = scale(input, w, h);
    var votes = new int[Color.values().length];
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        int a = alpha.getRGB(x, y) & 255;
        int pixel = pixels.getRGB(x, y);
        if (a > OPAQUE && x % SAMPLE_STRIDE == 0 && y % SAMPLE_STRIDE == 0) {
          votes[nearest(pixel).ordinal()]++;
        }
        int rgb = 0;
        for (int shift = 0; shift < 24; shift += 8) {
          int channel = (pixel >> shift) & 255;
          rgb |= (255 - (255 - channel) * a / 255) << shift;
        }
        pixels.setRGB(x, y, rgb);
      }
    }
    Color color =
        Collections.max(
            Arrays.asList(Color.values()), Comparator.comparingInt(c -> votes[c.ordinal()]));
    int left = Math.max(0, x0 - 3) * w / MASK, top = Math.max(0, y0 - 3) * h / MASK;
    int cw = Math.min(MASK, x1 + 4) * w / MASK - left, ch = Math.min(MASK, y1 + 4) * h / MASK - top;
    return onWhite(pixels.getSubimage(left, top, cw, ch), color);
  }

  /** Сопоставляет оттенок, насыщенность и яркость с цветами справочника. */
  private static Color nearest(int rgb) {
    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
    float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
    float h = hsb[0] * 360, s = hsb[1], v = hsb[2];
    if (v < .22 || (s < .16 && v < .32)) {
      return Color.BLACK;
    }
    if (s < .11) {
      return v > .81 ? Color.WHITE : Color.GREY;
    }
    if (h < 15 || h >= 335) {
      return v > .75 && s < .59 ? Color.PINK : Color.RED;
    }
    if (h < 50) {
      return v < .62 ? Color.BROWN : s < .49 ? Color.BEIGE : Color.ORANGE;
    }
    if (h < 75) {
      return v < .65 ? Color.KHAKI : Color.YELLOW;
    }
    if (h < 170) {
      return Color.GREEN;
    }
    if (h < 255) {
      return v > .78 && s < .53 ? Color.SKY : Color.BLUE;
    }
    return h < 310 ? Color.PURPLE : Color.PINK;
  }

  /** Возвращает понятное пользователю сообщение о неразличимом объекте. */
  private ResponseStatusException unclear() {
    return new ResponseStatusException(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "Не удалось выделить вещь. Снимите её целиком на контрастном однотонном фоне.");
  }
}
