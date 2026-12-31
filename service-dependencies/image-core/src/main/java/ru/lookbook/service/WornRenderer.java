package ru.lookbook.service;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.BitSet;
import ru.lookbook.dto.Dto.Projection;

/** Переносит контур одежды на карточку, сохраняя координаты кисти. */
class WornRenderer {
  private static final int N = ru.lookbook.dto.PhotoRecipe.REGION_SIDE;
  private static final double GARMENT_FILL = .82;

  /** Результат наложения маски с привязкой к исходнику для редактора. */
  record Rendering(BufferedImage image, Projection projection) {}

  /** Переносит маску на исходное разрешение с учётом цвета границ. */
  Rendering render(final BufferedImage input, final BitSet mask) {
    final var r = InstanceService.region(mask);
    final int w = input.getWidth(), h = input.getHeight(), side = ImageTensor.CARD_SIDE;
    final double zoom =
        side * GARMENT_FILL * N / Math.max(r.width() * (double) w, r.height() * (double) h);
    final int sw = (int) Math.round(w * zoom), sh = (int) Math.round(h * zoom);
    final int left = (int) Math.round(side * .5 - (r.left() + r.width() * .5) * sw / N);
    final int top = (int) Math.round(side * .5 - (r.top() + r.height() * .5) * sh / N);
    final var out =
        ImageTensor.canvas(input, side, new Rectangle(left, top, sw, sh), java.awt.Color.WHITE);
    final var small = ImageTensor.scale(input, N, N);
    final int[] rgb = small.getRGB(0, 0, N, N, null, 0, N);
    for (int j = 0; j < side; j++) {
      for (int i = 0; i < side; i++) {
        final double u = (i + .5 - left) * N / sw - .5, v = (j + .5 - top) * N / sh - .5;
        final int x = (int) Math.round(u), y = (int) Math.round(v);
        final int c = out.getRGB(i, j);
        if (x < 0 || x >= N || y < 0 || y >= N) {
          out.setRGB(i, j, 0xffffff);
          continue;
        }
        final int pos = y * N + x;
        final boolean inside = mask.get(pos);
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
            final int q = yy * N + xx, p = rgb[q];
            final int dr = ((p >> 16) & 255) - ((c >> 16) & 255),
                dg = ((p >> 8) & 255) - ((c >> 8) & 255),
                db = (p & 255) - (c & 255);
            final double d =
                1
                    + (dr * dr + dg * dg + db * db) / 900.0
                    + ((xx - u) * (xx - u) + (yy - v) * (yy - v)) * .56;
            final double weight = 1 / (d * d);
            if (mask.get(q)) {
              fg += weight;
            }
            all += weight;
          }
        }
        final double a = Math.clamp((fg / all - .29) / .42, 0, 1);
        int color = 0;
        for (int shift = 0; shift < 24; shift += 8) {
          color |= (int) Math.round(255 - (255 - ((c >> shift) & 255)) * a) << shift;
        }
        out.setRGB(i, j, color);
      }
    }
    return new Rendering(out, new Projection(left, top, sw, sh));
  }
}
