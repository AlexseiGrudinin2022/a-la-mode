package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto.Projection;

/** Отделяет одежду на человеке от кожи, волос и окружающих предметов. */
@Service
public class WornClothingService {
  private static final int BODY_SIDE = 256, LABEL_COUNT = 18, MIN_HEAD = 70, MIN_SKIN = 240;
  private static final String BODY_INPUT = "input_29";
  private static final int SMALL_ACCESSORY_AREA = 130, ACCESSORY_AREA = 320, GARMENT_AREA = 750;
  private static final double GARMENT_FILL = .82;

  private static final String SELFIE_MODEL = ImageTensor.MODELS + "selfie.onnx";
  private static final String SCHP_ATR_MODEL = ImageTensor.MODELS + "schp-atr.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.406f, .456f, .485f};
  private static final float[] CHANNEL_STD = new float[] {.225f, .224f, .229f};

  private static final int N = 512;
  private static final int AREA = N * N;
  private final OrtSession parser, body;

  public WornClothingService() throws OrtException {
    body = ImageTensor.openSession(SELFIE_MODEL);
    try {
      parser = ImageTensor.openSession(SCHP_ATR_MODEL);
    } catch (OrtException | RuntimeException error) {
      body.close();
      throw error;
    }
  }

  /** Закрывает обе модели распознавания. */
  @PreDestroy
  void close() throws OrtException {
    try {
      body.close();
    } finally {
      parser.close();
    }
  }

  /** Семантическая метка модели и запасной вид вещи. */
  @RequiredArgsConstructor
  enum Part {
    HAT(1, Kind.HAT),
    GLASSES(3, Kind.GLASSES),
    TOP(4, Kind.TEE),
    SKIRT(5, Kind.SKIRT),
    TROUSERS(6, Kind.PANTS),
    DRESS(7, Kind.DRESS),
    BELT(8, Kind.BELT),
    SHOES(9, Kind.SHOES),
    BAG(16, Kind.BAG),
    SCARF(17, Kind.SCARF);

    final int label;
    final Kind fallback;

    /** Выбирает совместимую категорию вещи с учётом участка тела. */
    Kind resolve(Kind prediction) {
      // Уточняем категорию только в пределах распознанной части одежды.
      if (prediction == null) {
        return null;
      }
      if (this == TOP
          && (prediction.group == Kind.TEE.group || prediction.group == Kind.JACKET.group)) {
        return prediction;
      }
      if (this == TROUSERS && (prediction == Kind.SHORTS || prediction == Kind.JEANS)) {
        return prediction;
      }
      if (this == SHOES && prediction.group == Kind.SHOES.group) {
        return prediction;
      }
      if (this == DRESS
          && (prediction.group == Kind.JACKET.group || prediction.group == Kind.TEE.group)) {
        return prediction;
      }
      if (this == TOP || this == TROUSERS || this == SKIRT || this == DRESS) {
        return fallback;
      }
      return prediction == fallback ? prediction : null;
    }
  }

  /** Выделенная часть одежды с привязкой к исходному кадру. */
  record Piece(Part part, BufferedImage image, Projection projection) {}

  // Вторая модель независимо распознаёт ткань, кожу, волосы и фон.
  /** Маски тела, кожи и одежды с признаком присутствия человека. */
  record Body(BitSet hidden, BitSet clothing, BitSet skinMask, boolean person) {}

  /** Находит признаки человека, одежды и открытой кожи. */
  Body locate(BufferedImage input) throws OrtException {
    var small = ImageTensor.scale(input, BODY_SIDE, BODY_SIDE);
    int[] rgb = small.getRGB(0, 0, BODY_SIDE, BODY_SIDE, null, 0, BODY_SIDE);
    float[] data = new float[rgb.length * 3];
    for (int p = 0; p < rgb.length; p++) {
      for (int c = 0; c < 3; c++) {
        data[p * 3 + c] = ((rgb[p] >> (16 - 8 * c)) & 255) / 255f;
      }
    }
    var hidden = new BitSet(AREA);
    var clothes = new BitSet(AREA);
    var skinMask = new BitSet(AREA);
    int skin = 0, head = 0;
    try (var tensor =
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(),
                java.nio.FloatBuffer.wrap(data),
                new long[] {1, BODY_SIDE, BODY_SIDE, 3});
        var result = body.run(Map.of(BODY_INPUT, tensor))) {
      var out = ((float[][][][]) result.get(0).getValue())[0];
      for (int y = 0; y < BODY_SIDE; y++) {
        for (int x = 0; x < BODY_SIDE; x++) {
          var row = out[y][x];
          float bodyScore = Math.max(row[1], Math.max(row[2], row[3]));
          float otherScore = Math.max(row[0], row[5]);
          if (bodyScore > Math.max(otherScore, row[4]) + .6) {
            if (row[2] == bodyScore || row[3] == bodyScore) {
              int start = 2 * y * N + 2 * x;
              skinMask.set(start, start + 2);
              skinMask.set(start + N, start + N + 2);
            }
            skin++;
            if (row[3] == bodyScore || row[1] == bodyScore) {
              head++;
            }
          }
          BitSet dest =
              bodyScore > Math.max(otherScore, row[4]) + .10
                      || row[0] > Math.max(row[4], row[5]) + 1.45
                  ? hidden
                  : row[4] > Math.max(otherScore, bodyScore) + .8 ? clothes : null;
          if (dest != null) {
            int start = 2 * y * N + 2 * x;
            dest.set(start, start + 2);
            dest.set(start + N, start + N + 2);
          }
        }
      }
    }
    return new Body(hidden, clothes, skinMask, head > MIN_HEAD || skin > MIN_SKIN);
  }

  /** Разделяет маски по типам одежды и объединяет парные части. */
  List<Piece> extract(BufferedImage input, Body bodyMask) throws OrtException {
    // Вход RGB нормализуется статистикой в порядке BGR, как при обучении модели.
    var logits =
        ((float[][][][]) ImageTensor.infer(parser, input, N, CHANNEL_MEAN, CHANNEL_STD))[0];
    BitSet[] masks = new BitSet[LABEL_COUNT];
    for (int k = 0; k < masks.length; k++) {
      masks[k] = new BitSet(AREA);
    }
    for (int y = 0; y < N; y++) {
      for (int x = 0; x < N; x++) {
        int label = 0;
        for (int k = 1; k < masks.length; k++) {
          if (logits[k][y][x] > logits[label][y][x]) {
            label = k;
          }
        }
        masks[label].set(y * N + x);
      }
    }
    masks[9].or(masks[10]);
    // Расширяем границу только на соседние пиксели с высокой вероятностью ткани.
    // Останавливаемся при переходе к другой вещи, например от рубашки к брюкам.
    var uncertain = (BitSet) bodyMask.clothing.clone();
    for (Part part : Part.values()) {
      uncertain.andNot(masks[part.label]);
    }
    var results = new ArrayList<Piece>();
    for (Part part : Part.values()) {
      var mask = masks[part.label];
      int min =
          switch (part) {
            case GLASSES, BELT -> SMALL_ACCESSORY_AREA;
            case HAT, BAG, SCARF, SHOES -> ACCESSORY_AREA;
            default -> GARMENT_AREA;
          };
      if (mask.cardinality() < min) {
        continue;
      }
      if (part == Part.TOP || part == Part.TROUSERS || part == Part.DRESS || part == Part.SKIRT) {
        for (int pass = 0; pass < 5; pass++) {
          var extra = new BitSet(AREA);
          for (int p = uncertain.nextSetBit(0); p >= 0; p = uncertain.nextSetBit(p + 1)) {
            if ((p >= N && mask.get(p - N))
                || mask.get(p + N)
                || (p % N > 0 && mask.get(p - 1))
                || (p % N < N - 1 && mask.get(p + 1))) {
              extra.set(p);
            }
          }
          if (extra.isEmpty()) {
            break;
          }
          mask.or(extra);
          uncertain.andNot(extra);
        }
        mask.andNot(bodyMask.hidden);
        if ((part == Part.TOP || part == Part.DRESS) && mask.cardinality() >= min) {
          refineHands(input, mask);
        }
      }
      var cleaned = clean(mask);
      if (cleaned.cardinality() < min) {
        continue;
      }
      results.add(render(input, cleaned, part));
    }
    return results;
  }

  // Для поиска руки на фоне груди увеличиваем фрагмент кадра.
  /** Уточняет маску рук на увеличенном участке торса. */
  private void refineHands(BufferedImage input, BitSet mask) throws OrtException {
    var r = InstanceService.region(mask);
    int w = input.getWidth(), h = input.getHeight();
    int dx = Math.max(2, r.width() / 9), dy = Math.max(2, r.height() / 10);
    int left = Math.max(0, r.left() - dx) * w / N, top = Math.max(0, r.top() - dy) * h / N;
    int right = Math.min(N, r.right() + 1 + dx) * w / N,
        bottom = Math.min(N, r.bottom() + 1 + dy) * h / N;
    if (right - left < 50 || bottom - top < 50) {
      return;
    }
    var detail = locate(input.getSubimage(left, top, right - left, bottom - top));
    var remove = new BitSet(AREA);
    for (int p = mask.nextSetBit(0); p >= 0; p = mask.nextSetBit(p + 1)) {
      int x = (int) (((p % N + .5) * w - left * N) / (right - left));
      int y = (int) (((p / N + .5) * h - top * N) / (bottom - top));
      if (x >= 0 && y >= 0 && x < N && y < N && detail.skinMask.get(y * N + x)) {
        remove.set(p);
      }
    }
    // Уточнение маски не должно вырезать крупные участки светлой ткани.
    if (remove.cardinality() < .2 * mask.cardinality()) {
      mask.andNot(remove);
    }
  }

  // Сохраняем отдельные рукава и штанины, удаляем шум и заполняем маленькие отверстия.
  /** Убирает мелкие фрагменты и заполняет небольшие отверстия, сохраняя рукава. */
  static BitSet clean(BitSet input) {
    var kept = new BitSet(AREA);
    int threshold = Math.max(32, input.cardinality() / 110);
    for (var connected : InstanceService.components((BitSet) input.clone(), threshold)) {
      kept.or(connected);
    }
    var holes = (BitSet) kept.clone();
    holes.flip(0, AREA);
    int max = Math.min(170, kept.cardinality() / 100);
    for (var hole : InstanceService.components(holes, 1)) {
      if (hole.cardinality() > max) {
        continue;
      }
      var r = InstanceService.region(hole);
      if (r.left() > 0 && r.top() > 0 && r.right() < N - 1 && r.bottom() < N - 1) {
        kept.or(hole);
      }
    }
    return kept;
  }

  /** Переносит маску на исходное разрешение с учётом цвета границ. */
  private Piece render(BufferedImage input, BitSet mask, Part part) {
    var r = InstanceService.region(mask);
    int w = input.getWidth(), h = input.getHeight(), side = ImageTensor.CARD_SIDE;
    double zoom =
        side * GARMENT_FILL * N / Math.max(r.width() * (double) w, r.height() * (double) h);
    int sw = (int) Math.round(w * zoom), sh = (int) Math.round(h * zoom);
    int left = (int) Math.round(side * .5 - (r.left() + r.width() * .5) * sw / N);
    int top = (int) Math.round(side * .5 - (r.top() + r.height() * .5) * sh / N);
    var out =
        ImageTensor.canvas(input, side, new Rectangle(left, top, sw, sh), java.awt.Color.WHITE);
    var small = ImageTensor.scale(input, N, N);
    int[] rgb = small.getRGB(0, 0, N, N, null, 0, N);
    for (int j = 0; j < side; j++) {
      for (int i = 0; i < side; i++) {
        double u = (i + .5 - left) * N / sw - .5, v = (j + .5 - top) * N / sh - .5;
        int x = (int) Math.round(u), y = (int) Math.round(v);
        int c = out.getRGB(i, j);
        if (x < 0 || x >= N || y < 0 || y >= N) {
          out.setRGB(i, j, 0xffffff);
          continue;
        }
        int pos = y * N + x;
        boolean inside = mask.get(pos);
        // Уточняем края на исходных пикселях, сохраняя принты и вышивку.
        if (x >= 3
            && y >= 3
            && x < N - 3
            && y < N - 3
            && mask.get(pos - 3) == inside
            && mask.get(pos + 3) == inside
            && mask.get(pos - 3 * N) == inside
            && mask.get(pos + 3 * N) == inside) {
          if (!inside) {
            out.setRGB(i, j, 0xffffff);
          }
          continue;
        }
        double all = 0, fg = 0;
        for (int yy = Math.max(0, y - 3); yy <= Math.min(N - 1, y + 3); yy++) {
          for (int xx = Math.max(0, x - 3); xx <= Math.min(N - 1, x + 3); xx++) {
            int q = yy * N + xx, p = rgb[q];
            int dr = ((p >> 16) & 255) - ((c >> 16) & 255),
                dg = ((p >> 8) & 255) - ((c >> 8) & 255),
                db = (p & 255) - (c & 255);
            double d =
                1
                    + (dr * dr + dg * dg + db * db) / 900.0
                    + ((xx - u) * (xx - u) + (yy - v) * (yy - v)) * .56;
            double weight = 1 / (d * d);
            if (mask.get(q)) {
              fg += weight;
            }
            all += weight;
          }
        }
        double a = Math.clamp((fg / all - .29) / .42, 0, 1);
        int color = 0;
        for (int shift = 0; shift < 24; shift += 8) {
          color |= (int) Math.round(255 - (255 - ((c >> shift) & 255)) * a) << shift;
        }
        out.setRGB(i, j, color);
      }
    }
    return new Piece(part, out, new Projection(left, top, sw, sh));
  }
}
