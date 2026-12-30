package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Kind;

/** Отделяет одежду на человеке от кожи, волос и окружающих предметов. */
@Service
public class WornClothingService {
  private static final int BODY_SIDE = 256, LABEL_COUNT = 18, MIN_HEAD = 70, MIN_SKIN = 240;
  private static final String BODY_INPUT = "input_29";
  private static final int SMALL_ACCESSORY_AREA = 130, ACCESSORY_AREA = 320, GARMENT_AREA = 750;

  private static final String SELFIE_MODEL = Inference.MODELS + "selfie.onnx";
  private static final String SCHP_ATR_MODEL = Inference.MODELS + "schp-atr.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.406f, .456f, .485f};
  private static final float[] CHANNEL_STD = new float[] {.225f, .224f, .229f};

  private static final int N = ru.lookbook.dto.PhotoRecipe.REGION_SIDE;
  private static final int AREA = N * N;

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
    Kind resolve(final Kind prediction) {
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
  record Piece(Part part, BitSet mask) {}

  // Вторая модель независимо распознаёт ткань, кожу, волосы и фон.
  /** Маски тела, кожи и одежды с признаком присутствия человека. */
  record Body(BitSet hidden, BitSet clothing, BitSet skinMask, boolean person) {}

  /** Находит признаки человека, одежды и открытой кожи. */
  Body locate(final ModelSessions models, final BufferedImage input) throws OrtException {
    final var small = ImageTensor.scale(input, BODY_SIDE, BODY_SIDE);
    final int[] rgb = small.getRGB(0, 0, BODY_SIDE, BODY_SIDE, null, 0, BODY_SIDE);
    final float[] data = new float[rgb.length * 3];
    for (int p = 0; p < rgb.length; p++) {
      for (int c = 0; c < 3; c++) {
        data[p * 3 + c] = ((rgb[p] >> (16 - 8 * c)) & 255) / 255f;
      }
    }
    final var hidden = new BitSet(AREA);
    final var clothes = new BitSet(AREA);
    final var skinMask = new BitSet(AREA);
    int skin = 0, head = 0;
    try (var tensor =
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(),
                java.nio.FloatBuffer.wrap(data),
                new long[] {1, BODY_SIDE, BODY_SIDE, 3});
        var result = models.get(SELFIE_MODEL).run(Map.of(BODY_INPUT, tensor))) {
      final var out = ((float[][][][]) result.get(0).getValue())[0];
      for (int y = 0; y < BODY_SIDE; y++) {
        for (int x = 0; x < BODY_SIDE; x++) {
          final var row = out[y][x];
          final float bodyScore = Math.max(row[1], Math.max(row[2], row[3]));
          final float otherScore = Math.max(row[0], row[5]);
          if (bodyScore > Math.max(otherScore, row[4]) + .6) {
            if (row[2] == bodyScore || row[3] == bodyScore) {
              final int start = 2 * y * N + 2 * x;
              skinMask.set(start, start + 2);
              skinMask.set(start + N, start + N + 2);
            }
            skin++;
            if (row[3] == bodyScore || row[1] == bodyScore) {
              head++;
            }
          }
          final BitSet dest =
              bodyScore > Math.max(otherScore, row[4]) + .10
                      || row[0] > Math.max(row[4], row[5]) + 1.45
                  ? hidden
                  : row[4] > Math.max(otherScore, bodyScore) + .8 ? clothes : null;
          if (dest != null) {
            final int start = 2 * y * N + 2 * x;
            dest.set(start, start + 2);
            dest.set(start + N, start + N + 2);
          }
        }
      }
    }
    return new Body(hidden, clothes, skinMask, head > MIN_HEAD || skin > MIN_SKIN);
  }

  /** Разделяет маски по типам одежды и объединяет парные части. */
  List<Piece> extract(final ModelSessions models, final BufferedImage input, final Body bodyMask)
      throws OrtException {
    // Вход RGB нормализуется статистикой в порядке BGR, как при обучении модели.
    final var logits =
        ((float[][][][])
                Inference.infer(models.get(SCHP_ATR_MODEL), input, N, CHANNEL_MEAN, CHANNEL_STD))
            [0];
    final BitSet[] masks = new BitSet[LABEL_COUNT];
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
    final var uncertain = (BitSet) bodyMask.clothing.clone();
    for (final Part part : Part.values()) {
      uncertain.andNot(masks[part.label]);
    }
    final var results = new ArrayList<Piece>();
    for (final Part part : Part.values()) {
      final var mask = masks[part.label];
      final int min =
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
          final var extra = new BitSet(AREA);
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
          refineHands(models, input, mask);
        }
      }
      final var cleaned = clean(mask);
      if (cleaned.cardinality() < min) {
        continue;
      }
      results.add(new Piece(part, cleaned));
    }
    return results;
  }

  // Для поиска руки на фоне груди увеличиваем фрагмент кадра.
  /** Уточняет маску рук на увеличенном участке торса. */
  private void refineHands(final ModelSessions models, final BufferedImage input, final BitSet mask)
      throws OrtException {
    final var r = InstanceService.region(mask);
    final int w = input.getWidth(), h = input.getHeight();
    final int dx = Math.max(2, r.width() / 9), dy = Math.max(2, r.height() / 10);
    final int left = Math.max(0, r.left() - dx) * w / N, top = Math.max(0, r.top() - dy) * h / N;
    final int right = Math.min(N, r.right() + 1 + dx) * w / N,
        bottom = Math.min(N, r.bottom() + 1 + dy) * h / N;
    if (right - left < 50 || bottom - top < 50) {
      return;
    }
    final var detail = locate(models, input.getSubimage(left, top, right - left, bottom - top));
    final var remove = new BitSet(AREA);
    for (int p = mask.nextSetBit(0); p >= 0; p = mask.nextSetBit(p + 1)) {
      final int x = (int) (((p % N + .5) * w - left * N) / (right - left));
      final int y = (int) (((p / N + .5) * h - top * N) / (bottom - top));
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
  static BitSet clean(final BitSet input) {
    final var kept = new BitSet(AREA);
    final int threshold = Math.max(32, input.cardinality() / 110);
    for (final var connected : InstanceService.components((BitSet) input.clone(), threshold)) {
      kept.or(connected);
    }
    final var holes = (BitSet) kept.clone();
    holes.flip(0, AREA);
    final int max = Math.min(170, kept.cardinality() / 100);
    for (final var hole : InstanceService.components(holes, 1)) {
      if (hole.cardinality() > max) {
        continue;
      }
      final var r = InstanceService.region(hole);
      if (r.left() > 0 && r.top() > 0 && r.right() < N - 1 && r.bottom() < N - 1) {
        kept.or(hole);
      }
    }
    return kept;
  }
}
