package ru.lookbook.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Подготавливает растровые изображения для анализа и рендера. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ImageTensor {
  static final int CARD_SIDE = 800;
  private static final int PAPER_LEVEL = 244;

  /** Проверяет, что все цветовые каналы входят в диапазон нейтрального фона. */
  static boolean paper(final int rgb) {
    return (rgb >> 16 & 255) >= PAPER_LEVEL
        && (rgb >> 8 & 255) >= PAPER_LEVEL
        && (rgb & 255) >= PAPER_LEVEL;
  }

  /** Масштабирует изображение до входных размеров модели. */
  static BufferedImage scale(final BufferedImage src, final int width, final int height) {
    return render(src, width, height, new Rectangle(0, 0, width, height), Color.WHITE);
  }

  /** Размещает кадр на квадратном холсте. Область отрисовки может выходить за его границы. */
  static BufferedImage canvas(
      final BufferedImage src, final int side, final Rectangle area, final Color background) {
    return render(src, side, side, area, background);
  }

  /** Приводит снимок к RGB, сохраняя белый цвет под прозрачными пикселями. */
  private static BufferedImage render(
      final BufferedImage src,
      final int width,
      final int height,
      final Rectangle area,
      final Color background) {
    final var target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    final Graphics2D g = target.createGraphics();
    try {
      g.setColor(background);
      g.fillRect(0, 0, width, height);
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(src, area.x, area.y, area.width, area.height, Color.WHITE, null);
      return target;
    } finally {
      g.dispose();
    }
  }
}
