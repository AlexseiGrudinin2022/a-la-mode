package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import ru.lookbook.config.Limits;

/** Ищет отдельные вещи на предметном снимке, сохраняя маски в общей системе координат. */
@Service
public class InstanceService {
  private static final int MAX_PROPOSALS = 60, MIN_SIDE = 12, ROW_HEIGHT = 76, PROTOTYPES = 32;
  private static final float MIN_CONFIDENCE = .43f;
  private static final double MAX_OVERLAP = .60;
  private static final java.awt.Color PADDING = new java.awt.Color(114, 114, 114);

  private static final String FASTSAM_S_MODEL = ImageTensor.MODELS + "fastsam-s.onnx";

  static final int SIZE = ru.lookbook.dto.PhotoRecipe.REGION_SIDE;
  private static final int AREA = SIZE * SIZE, GRID = SIZE / 4;
  private static final Comparator<BitSet> BIGGEST =
      Comparator.comparingInt(BitSet::cardinality).reversed();

  /** Границы предмета и его маска. */
  record Region(BitSet pixels, int left, int top, int right, int bottom) {
    /** Вычисляет ширину выделенной области. */
    int width() {
      return right - left + 1;
    }

    /** Вычисляет высоту выделенной области. */
    int height() {
      return bottom - top + 1;
    }

    /** Возвращает центр области по горизонтали. */
    int centerX() {
      return (left + right) / 2;
    }

    /** Возвращает центр области по вертикали. */
    int centerY() {
      return (top + bottom) / 2;
    }
  }

  /** Области предметов и параметры исходного кадра. */
  record Frame(int x, int y, int w, int h, List<Region> regions) {
    /** Отделяет выбранную маску от остальных объектов кадра. */
    BufferedImage isolate(BufferedImage input, BitSet mask) {
      var bounds = region(mask);
      int pad = 5;
      int left = Math.max(x, bounds.left - pad), top = Math.max(y, bounds.top - pad);
      int right = Math.min(x + w, bounds.right + pad + 1),
          bottom = Math.min(y + h, bounds.bottom + pad + 1);
      int sx = (left - x) * input.getWidth() / w, sy = (top - y) * input.getHeight() / h;
      int width = Math.max(1, (right - x) * input.getWidth() / w - sx);
      int height = Math.max(1, (bottom - y) * input.getHeight() / h - sy);
      var matte = new BufferedImage(right - left, bottom - top, BufferedImage.TYPE_INT_RGB);
      for (int j = top; j < bottom; j++) {
        for (int i = left; i < right; i++) {
          if (mask.get(j * SIZE + i)) {
            matte.setRGB(i - left, j - top, 0xffffff);
          }
        }
      }
      var alpha = ImageTensor.scale(matte, width, height);
      var copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      for (int j = 0; j < height; j++) {
        for (int i = 0; i < width; i++) {
          int color = input.getRGB(i + sx, j + sy);
          int a = alpha.getRGB(i, j) & 255;
          int rgb = 0;
          for (int s = 0; s < 24; s += 8) {
            rgb |= (255 - (255 - ((color >> s) & 255)) * a / 255) << s;
          }
          copy.setRGB(i, j, rgb);
        }
      }
      return copy;
    }
  }

  /** Вычисляет масштаб и отступы без обращения к модели. */
  static Frame layout(BufferedImage input) {
    double ratio = (double) SIZE / Math.max(input.getWidth(), input.getHeight());
    int w = Math.max(1, (int) Math.round(input.getWidth() * ratio));
    int h = Math.max(1, (int) Math.round(input.getHeight() * ratio));
    int x = (SIZE - w) / 2, y = (SIZE - h) / 2;
    return new Frame(x, y, w, h, List.of());
  }

  /** Подготавливает пиксели в общей системе координат масок. */
  static int[] pixels(BufferedImage input, Frame area) {
    var bounds = new Rectangle(area.x, area.y, area.w, area.h);
    return ImageTensor.canvas(input, SIZE, bounds, PADDING).getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
  }

  /** Выделяет и сортирует самостоятельные области с подавлением повторов. */
  Frame detect(ModelSessions models, BufferedImage input) throws OrtException {
    var area = layout(input);
    int x = area.x, y = area.y, w = area.w, h = area.h;
    int[] rgb = pixels(input, area);
    int min = Math.max(100, w * h / 650);
    var instances = predict(models, rgb, x, y, w, h, min);
    var foreground = flatForeground(rgb, x, y, w, h);
    List<BitSet> masks = new ArrayList<>();
    if (foreground != null) {
      // Сохраняем вещь целиком, даже если сеть дополнительно нашла рукава или пуговицы.
      for (var component : components(foreground, min)) {
        var parts = new ArrayList<BitSet>();
        for (var detected : instances) {
          var inside = intersection(component, detected);
          double minimumShare = component.cardinality() > w * h * .24 ? .05 : .105;
          if (inside.cardinality() < Math.max(min, component.cardinality() * minimumShare)
              || inside.cardinality() < detected.cardinality() * .58
              || inside.cardinality() > component.cardinality() * .88) {
            continue;
          }
          if (parts.stream().noneMatch(p -> overlap(inside, p) > .45)) {
            parts.add(inside);
          }
        }
        if (parts.size() < 2) {
          masks.add(component);
          continue;
        }
        var remainder = (BitSet) component.clone();
        for (var part : parts) {
          part.and(remainder);
          trimContrast(part, rgb);
          var contiguous = components((BitSet) part.clone(), Math.max(14, part.cardinality() / 22));
          part.clear();
          contiguous.forEach(part::or);
          remainder.andNot(part);
          if (part.cardinality() >= min) {
            masks.add(part);
          }
        }
        for (var fragment : components(remainder, Math.max(min, component.cardinality() / 12))) {
          masks.add(fragment);
        }
      }
    } else {
      for (var mask : instances) {
        if (masks.stream().anyMatch(prev -> overlap(prev, mask) > MAX_OVERLAP)) {
          continue;
        }
        for (var prev : masks) {
          mask.andNot(prev);
        }
        if (mask.cardinality() >= min) {
          masks.add(mask);
        }
      }
    }
    var regions =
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
      ModelSessions models, int[] rgb, int x, int y, int w, int h, int min) throws OrtException {
    var tensor = new float[3 * AREA];
    for (int i = 0; i < AREA; i++) {
      for (int c = 0; c < 3; c++) {
        tensor[i + c * AREA] = ((rgb[i] >> (16 - 8 * c)) & 255) / 255f;
      }
    }
    try (var in =
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), FloatBuffer.wrap(tensor), new long[] {1, 3, SIZE, SIZE});
        var out = models.get(FASTSAM_S_MODEL).run(Map.of("images", in))) {
      var box = ((float[][][]) out.get(0).getValue())[0];
      var proto = ((float[][][][]) out.get(1).getValue())[0];
      var order = new ArrayList<Integer>();
      for (int i = 0; i < box[0].length; i++) {
        if (box[4][i] > MIN_CONFIDENCE) {
          order.add(i);
        }
      }
      order.sort(Comparator.comparingDouble(i -> -box[4][i]));
      var results = new ArrayList<BitSet>();
      for (int index : order) {
        if (results.size() >= MAX_PROPOSALS) {
          break;
        }
        int l = Math.max(x, (int) (box[0][index] - box[2][index] / 2) - 2);
        int t = Math.max(y, (int) (box[1][index] - box[3][index] / 2) - 2);
        int r = Math.min(x + w, (int) (box[0][index] + box[2][index] / 2) + 2);
        int b = Math.min(y + h, (int) (box[1][index] + box[3][index] / 2) + 2);
        if ((r - l) * (b - t) < min || (r - l) * (b - t) > w * h * .9) {
          continue;
        }
        // Восстанавливаем маску из прототипов и применяем билинейную интерполяцию.
        float[] logits = new float[GRID * GRID];
        for (int k = 0; k < PROTOTYPES; k++) {
          float weight = box[k + 5][index];
          for (int j = Math.max(0, t / 4 - 1); j < Math.min(GRID, b / 4 + 2); j++) {
            for (int i = Math.max(0, l / 4 - 1); i < Math.min(GRID, r / 4 + 2); i++) {
              logits[j * GRID + i] += weight * proto[k][j][i];
            }
          }
        }
        var mask = new BitSet(AREA);
        for (int j = t; j < b; j++) {
          float v = Math.clamp((j - 1.5f) / 4, 0f, GRID - 1.001f);
          int row = (int) v * GRID;
          float dy = v - (int) v;
          for (int i = l; i < r; i++) {
            float u = Math.clamp((i - 1.5f) / 4, 0f, GRID - 1.001f);
            int idx = row + (int) u;
            float dx = u - (int) u;
            float a = logits[idx] * (1 - dx) + logits[idx + 1] * dx;
            float d = logits[idx + GRID] * (1 - dx) + logits[idx + GRID + 1] * dx;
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
                p -> overlap(mask, p) > .77 && mask.cardinality() < 1.25 * p.cardinality())) {
          results.add(mask);
        }
      }
      // Из вложенных предложений предпочитаем отдельные вещи общему силуэту.
      results.removeIf(
          parent -> {
            var pieces =
                results.stream()
                    .filter(
                        p ->
                            p.cardinality() < parent.cardinality() * .81
                                && p.cardinality() > parent.cardinality() * .18
                                && overlap(parent, p) > .72)
                    .toList();
            return pieces.stream()
                .anyMatch(a -> pieces.stream().anyMatch(b -> a != b && overlap(a, b) < .15));
          });
      results.sort(BIGGEST);
      return results;
    }
  }

  /** Ищет передний план при достаточно однородной границе кадра. */
  static BitSet flatForeground(int[] rgb, int x, int y, int w, int h) {
    int[] border = new int[2 * (w + h)];
    for (int i = 0; i < w; i++) {
      border[i] = rgb[y * SIZE + x + i];
      border[w + i] = rgb[(y + h - 1) * SIZE + x + i];
    }
    for (int j = 0; j < h; j++) {
      border[2 * w + j] = rgb[(y + j) * SIZE + x];
      border[2 * w + h + j] = rgb[(y + j) * SIZE + x + w - 1];
    }
    int bg = 0;
    for (int c = 0; c < 24; c += 8) {
      final int shift = c;
      int median =
          Arrays.stream(border)
              .map(pixel -> (pixel >> shift) & 255)
              .sorted()
              .toArray()[border.length / 2];
      bg |= median << c;
    }
    int match = 0;
    for (int pixel : border) {
      if (delta(pixel, bg) < 20) {
        match++;
      }
    }
    if (match < border.length * .53) {
      return null;
    }
    var foreground = new BitSet(AREA);
    for (int j = y; j < y + h; j++) {
      for (int i = x; i < x + w; i++) {
        int p = j * SIZE + i;
        if (delta(rgb[p], bg) > 10) {
          foreground.set(p);
        }
      }
    }
    if (foreground.cardinality() > w * h * .80) {
      return null;
    }
    return foreground;
  }

  // В месте перекрытия маска может захватить часть соседней вещи.
  // Убираем контрастные участки только на внешней границе светлой ткани.
  /** Отсекает тёмные фрагменты соседнего предмета на краю светлой вещи. */
  private static void trimContrast(BitSet part, int[] rgb) {
    int light = 0;
    var dark = new BitSet();
    for (int p = part.nextSetBit(0); p >= 0; p = part.nextSetBit(p + 1)) {
      int v = (((rgb[p] >> 16) & 255) + ((rgb[p] >> 8) & 255) + (rgb[p] & 255)) / 3;
      if (v > 174) {
        light++;
      }
      if (v < 137) {
        dark.set(p);
      }
    }
    if (light < part.cardinality() * .82 || dark.isEmpty()) {
      return;
    }
    for (var group : components(dark, 12)) {
      int outside = 0;
      for (int p = group.nextSetBit(0); p >= 0; p = group.nextSetBit(p + 1)) {
        if (p < SIZE
            || !part.get(p - 1)
            || !part.get(p + 1)
            || !part.get(p - SIZE)
            || !part.get(p + SIZE)) {
          outside++;
        }
      }
      if (outside > Math.sqrt(group.cardinality())) {
        part.andNot(group);
      }
    }
  }

  /** Находит максимальную разницу цветовых каналов. */
  private static int delta(int a, int b) {
    int diff = 0;
    for (int s = 0; s <= 16; s += 8) {
      diff = Math.max(diff, Math.abs(((a >> s) & 255) - ((b >> s) & 255)));
    }
    return diff;
  }

  /** Измеряет долю перекрытия масок. */
  private static double overlap(BitSet a, BitSet b) {
    return intersection(a, b).cardinality() / (double) Math.min(a.cardinality(), b.cardinality());
  }

  /** Подсчитывает общие пиксели масок. */
  private static BitSet intersection(BitSet a, BitSet b) {
    BitSet copy = (BitSet) a.clone();
    copy.and(b);
    return copy;
  }

  /** Определяет границы маски на квадратном холсте. */
  static Region region(BitSet set) {
    int left = SIZE, right = 0;
    for (int p = set.nextSetBit(0); p >= 0; p = set.nextSetBit(p + 1)) {
      left = Math.min(left, p % SIZE);
      right = Math.max(right, p % SIZE);
    }
    return new Region(set, left, set.nextSetBit(0) / SIZE, right, (set.length() - 1) / SIZE);
  }

  /** Выделяет связные компоненты не меньше заданной площади. */
  static List<BitSet> components(BitSet pixels, int min) {
    List<BitSet> output = new ArrayList<>();
    int[] queue = new int[AREA];
    for (int start = pixels.nextSetBit(0); start >= 0; start = pixels.nextSetBit(start + 1)) {
      int tail = 1;
      queue[0] = start;
      pixels.clear(start);
      for (int head = 0; head < tail; head++) {
        int p = queue[head];
        for (int j = -1; j <= 1; j++) {
          for (int i = -1; i <= 1; i++) {
            int next = p + j * SIZE + i;
            if (next < 0
                || next >= AREA
                || p % SIZE + i < 0
                || p % SIZE + i >= SIZE
                || !pixels.get(next)) {
              continue;
            }
            pixels.clear(next);
            queue[tail++] = next;
          }
        }
      }
      if (tail >= min) {
        var mask = new BitSet();
        for (int i = 0; i < tail; i++) {
          mask.set(queue[i]);
        }
        output.add(mask);
      }
    }
    return output;
  }
}
