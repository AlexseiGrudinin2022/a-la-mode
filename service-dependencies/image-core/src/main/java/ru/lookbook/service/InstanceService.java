package ru.lookbook.service;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Ищет отдельные вещи на предметном снимке, сохраняя маски в общей системе координат. */
@lombok.experimental.UtilityClass
public class InstanceService {
  private static final java.awt.Color PADDING = new java.awt.Color(114, 114, 114);

  static final int SIZE = ru.lookbook.dto.PhotoRecipe.REGION_SIDE;
  private static final int AREA = SIZE * SIZE;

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
    BufferedImage isolate(final BufferedImage input, final BitSet mask) {
      final var bounds = region(mask);
      final int pad = 5;
      final int left = Math.max(x, bounds.left - pad), top = Math.max(y, bounds.top - pad);
      final int right = Math.min(x + w, bounds.right + pad + 1),
          bottom = Math.min(y + h, bounds.bottom + pad + 1);
      final int sx = (left - x) * input.getWidth() / w, sy = (top - y) * input.getHeight() / h;
      final int width = Math.max(1, (right - x) * input.getWidth() / w - sx);
      final int height = Math.max(1, (bottom - y) * input.getHeight() / h - sy);
      final var matte = new BufferedImage(right - left, bottom - top, BufferedImage.TYPE_INT_RGB);
      for (int j = top; j < bottom; j++) {
        for (int i = left; i < right; i++) {
          if (mask.get(j * SIZE + i)) {
            matte.setRGB(i - left, j - top, 0xffffff);
          }
        }
      }
      final var alpha = ImageTensor.scale(matte, width, height);
      final var copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      for (int j = 0; j < height; j++) {
        for (int i = 0; i < width; i++) {
          final int color = input.getRGB(i + sx, j + sy);
          final int a = alpha.getRGB(i, j) & 255;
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
  static Frame layout(final BufferedImage input) {
    final double ratio = (double) SIZE / Math.max(input.getWidth(), input.getHeight());
    final int w = Math.max(1, (int) Math.round(input.getWidth() * ratio));
    final int h = Math.max(1, (int) Math.round(input.getHeight() * ratio));
    final int x = (SIZE - w) / 2, y = (SIZE - h) / 2;
    return new Frame(x, y, w, h, List.of());
  }

  /** Подготавливает пиксели в общей системе координат масок. */
  static int[] pixels(final BufferedImage input, final Frame area) {
    final var bounds = new Rectangle(area.x, area.y, area.w, area.h);
    return ImageTensor.canvas(input, SIZE, bounds, PADDING).getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
  }

  /** Ищет передний план при достаточно однородной границе кадра. */
  static BitSet flatForeground(
      final int[] rgb, final int x, final int y, final int w, final int h) {
    final int[] border = new int[2 * (w + h)];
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
      final int median =
          Arrays.stream(border)
              .map(pixel -> (pixel >> shift) & 255)
              .sorted()
              .toArray()[border.length / 2];
      bg |= median << c;
    }
    int match = 0;
    for (final int pixel : border) {
      if (delta(pixel, bg) < 20) {
        match++;
      }
    }
    if (match < border.length * .53) {
      return null;
    }
    final var foreground = new BitSet(AREA);
    for (int j = y; j < y + h; j++) {
      for (int i = x; i < x + w; i++) {
        final int p = j * SIZE + i;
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
  static void trimContrast(final BitSet part, final int[] rgb) {
    int light = 0;
    final var dark = new BitSet();
    for (int p = part.nextSetBit(0); p >= 0; p = part.nextSetBit(p + 1)) {
      final int v = (((rgb[p] >> 16) & 255) + ((rgb[p] >> 8) & 255) + (rgb[p] & 255)) / 3;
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
    for (final var group : components(dark, 12)) {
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
  private static int delta(final int a, final int b) {
    int diff = 0;
    for (int s = 0; s <= 16; s += 8) {
      diff = Math.max(diff, Math.abs(((a >> s) & 255) - ((b >> s) & 255)));
    }
    return diff;
  }

  /** Измеряет долю перекрытия масок. */
  static double overlap(final BitSet a, final BitSet b) {
    return intersection(a, b).cardinality() / (double) Math.min(a.cardinality(), b.cardinality());
  }

  /** Подсчитывает общие пиксели масок. */
  static BitSet intersection(final BitSet a, final BitSet b) {
    final BitSet copy = (BitSet) a.clone();
    copy.and(b);
    return copy;
  }

  /** Определяет границы маски на квадратном холсте. */
  static Region region(final BitSet set) {
    int left = SIZE, right = 0;
    for (int p = set.nextSetBit(0); p >= 0; p = set.nextSetBit(p + 1)) {
      left = Math.min(left, p % SIZE);
      right = Math.max(right, p % SIZE);
    }
    return new Region(set, left, set.nextSetBit(0) / SIZE, right, (set.length() - 1) / SIZE);
  }

  /** Выделяет связные компоненты не меньше заданной площади. */
  static List<BitSet> components(final BitSet pixels, final int min) {
    final List<BitSet> output = new ArrayList<>();
    final int[] queue = new int[AREA];
    for (int start = pixels.nextSetBit(0); start >= 0; start = pixels.nextSetBit(start + 1)) {
      int tail = 1;
      queue[0] = start;
      pixels.clear(start);
      for (int head = 0; head < tail; head++) {
        final int p = queue[head];
        for (int j = -1; j <= 1; j++) {
          for (int i = -1; i <= 1; i++) {
            final int next = p + j * SIZE + i;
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
        final var mask = new BitSet();
        for (int i = 0; i < tail; i++) {
          mask.set(queue[i]);
        }
        output.add(mask);
      }
    }
    return output;
  }
}
