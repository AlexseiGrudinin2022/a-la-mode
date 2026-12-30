package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import ru.lookbook.config.Limits;
import ru.lookbook.service.InstanceService.Frame;
import ru.lookbook.service.InstanceService.Region;

/** Ищет отдельные вещи на предметном снимке, сохраняя маски в общей системе координат. */
@Service
public class InstanceDetector {
  private static final int MAX_PROPOSALS = 60, MIN_SIDE = 12, ROW_HEIGHT = 76, PROTOTYPES = 32;
  private static final float MIN_CONFIDENCE = .43f;
  private static final double MAX_OVERLAP = .60;

  private static final String FASTSAM_S_MODEL = Inference.MODELS + "fastsam-s.onnx";

  static final int SIZE = ru.lookbook.dto.PhotoRecipe.REGION_SIDE;
  private static final int AREA = SIZE * SIZE, GRID = SIZE / 4;
  private static final Comparator<BitSet> BIGGEST =
      Comparator.comparingInt(BitSet::cardinality).reversed();

  /** Выделяет и сортирует самостоятельные области с подавлением повторов. */
  Frame detect(final ModelSessions models, final BufferedImage input) throws OrtException {
    final var area = InstanceService.layout(input);
    final int x = area.x(), y = area.y(), w = area.w(), h = area.h();
    final int[] rgb = InstanceService.pixels(input, area);
    final int min = Math.max(100, w * h / 650);
    final var instances = predict(models, rgb, x, y, w, h, min);
    final var foreground = InstanceService.flatForeground(rgb, x, y, w, h);
    final List<BitSet> masks = new ArrayList<>();
    if (foreground != null) {
      // Сохраняем вещь целиком, даже если сеть дополнительно нашла рукава или пуговицы.
      for (final var component : InstanceService.components(foreground, min)) {
        final var parts = new ArrayList<BitSet>();
        for (final var detected : instances) {
          final var inside = InstanceService.intersection(component, detected);
          final double minimumShare = component.cardinality() > w * h * .24 ? .05 : .105;
          if (inside.cardinality() < Math.max(min, component.cardinality() * minimumShare)
              || inside.cardinality() < detected.cardinality() * .58
              || inside.cardinality() > component.cardinality() * .88) {
            continue;
          }
          if (parts.stream().noneMatch(p -> InstanceService.overlap(inside, p) > .45)) {
            parts.add(inside);
          }
        }
        if (parts.size() < 2) {
          masks.add(component);
          continue;
        }
        final var remainder = (BitSet) component.clone();
        for (final var part : parts) {
          part.and(remainder);
          InstanceService.trimContrast(part, rgb);
          final var contiguous =
              InstanceService.components(
                  (BitSet) part.clone(), Math.max(14, part.cardinality() / 22));
          part.clear();
          contiguous.forEach(part::or);
          remainder.andNot(part);
          if (part.cardinality() >= min) {
            masks.add(part);
          }
        }
        for (final var fragment :
            InstanceService.components(remainder, Math.max(min, component.cardinality() / 12))) {
          masks.add(fragment);
        }
      }
    } else {
      for (final var mask : instances) {
        if (masks.stream().anyMatch(prev -> InstanceService.overlap(prev, mask) > MAX_OVERLAP)) {
          continue;
        }
        for (final var prev : masks) {
          mask.andNot(prev);
        }
        if (mask.cardinality() >= min) {
          masks.add(mask);
        }
      }
    }
    final var regions =
        masks.stream()
            .sorted(BIGGEST)
            .map(InstanceService::region)
            .filter(r -> r.width() >= MIN_SIDE && r.height() >= MIN_SIDE)
            .limit(Limits.BATCH_ITEMS)
            .sorted(
                Comparator.comparingInt((Region r) -> r.centerY() / ROW_HEIGHT)
                    .thenComparingInt(Region::centerX))
            .toList();
    return new Frame(x, y, w, h, regions);
  }

  /** Преобразует выход модели в маски отдельных предметов. */
  private List<BitSet> predict(
      final ModelSessions models,
      final int[] rgb,
      final int x,
      final int y,
      final int w,
      final int h,
      final int min)
      throws OrtException {
    final var tensor = new float[3 * AREA];
    for (int i = 0; i < AREA; i++) {
      for (int c = 0; c < 3; c++) {
        tensor[i + c * AREA] = ((rgb[i] >> (16 - 8 * c)) & 255) / 255f;
      }
    }
    try (var in =
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(),
                FloatBuffer.wrap(tensor),
                new long[] {1, 3, SIZE, SIZE});
        var out = models.get(FASTSAM_S_MODEL).run(Map.of("images", in))) {
      final var box = ((float[][][]) out.get(0).getValue())[0];
      final var proto = ((float[][][][]) out.get(1).getValue())[0];
      final var order = new ArrayList<Integer>();
      for (int i = 0; i < box[0].length; i++) {
        if (box[4][i] > MIN_CONFIDENCE) {
          order.add(i);
        }
      }
      order.sort(Comparator.comparingDouble(i -> -box[4][i]));
      final var results = new ArrayList<BitSet>();
      for (final int index : order) {
        if (results.size() >= MAX_PROPOSALS) {
          break;
        }
        final int l = Math.max(x, (int) (box[0][index] - box[2][index] / 2) - 2);
        final int t = Math.max(y, (int) (box[1][index] - box[3][index] / 2) - 2);
        final int r = Math.min(x + w, (int) (box[0][index] + box[2][index] / 2) + 2);
        final int b = Math.min(y + h, (int) (box[1][index] + box[3][index] / 2) + 2);
        if ((r - l) * (b - t) < min || (r - l) * (b - t) > w * h * .9) {
          continue;
        }
        // Восстанавливаем маску из прототипов и применяем билинейную интерполяцию.
        final float[] logits = new float[GRID * GRID];
        for (int k = 0; k < PROTOTYPES; k++) {
          final float weight = box[k + 5][index];
          for (int j = Math.max(0, t / 4 - 1); j < Math.min(GRID, b / 4 + 2); j++) {
            for (int i = Math.max(0, l / 4 - 1); i < Math.min(GRID, r / 4 + 2); i++) {
              logits[j * GRID + i] += weight * proto[k][j][i];
            }
          }
        }
        final var mask = new BitSet(AREA);
        for (int j = t; j < b; j++) {
          final float v = Math.clamp((j - 1.5f) / 4, 0f, GRID - 1.001f);
          final int row = (int) v * GRID;
          final float dy = v - (int) v;
          for (int i = l; i < r; i++) {
            final float u = Math.clamp((i - 1.5f) / 4, 0f, GRID - 1.001f);
            final int idx = row + (int) u;
            final float dx = u - (int) u;
            final float a = logits[idx] * (1 - dx) + logits[idx + 1] * dx;
            final float d = logits[idx + GRID] * (1 - dx) + logits[idx + GRID + 1] * dx;
            if (a * (1 - dy) + d * dy > 0) {
              mask.set(j * SIZE + i);
            }
          }
        }
        if (mask.cardinality() < min || mask.cardinality() > w * h * .79) {
          continue;
        }
        if (results.stream()
            .noneMatch(
                p ->
                    InstanceService.overlap(mask, p) > .77
                        && mask.cardinality() < 1.25 * p.cardinality())) {
          results.add(mask);
        }
      }
      // Из вложенных предложений предпочитаем отдельные вещи общему силуэту.
      results.removeIf(
          parent -> {
            final var pieces =
                results.stream()
                    .filter(
                        p ->
                            p.cardinality() < parent.cardinality() * .81
                                && p.cardinality() > parent.cardinality() * .18
                                && InstanceService.overlap(parent, p) > .72)
                    .toList();
            return pieces.stream()
                .anyMatch(
                    a ->
                        pieces.stream()
                            .anyMatch(b -> a != b && InstanceService.overlap(a, b) < .15));
          });
      results.sort(BIGGEST);
      return results;
    }
  }
}
