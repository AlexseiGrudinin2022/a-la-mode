package ru.lookbook.service;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import ru.lookbook.dto.ImageFailure;

/** Единая проверка размеров и прореживание пикселей по обе стороны REST. */
class PhotoDecoder {
  private static final int MIN_SIDE = 64, MAX_PIXELS = 16_000_000, DECODE_SIDE = 1200;

  /** Проверяет формат и габариты до декодирования, уменьшая крупные снимки. */
  BufferedImage decode(final byte[] file) throws IOException {
    try (var input = new java.io.ByteArrayInputStream(file);
        var stream = new MemoryCacheImageInputStream(input)) {
      final var readers = ImageIO.getImageReaders(stream);
      if (readers.hasNext()) {
        final var reader = readers.next();
        try {
          reader.setInput(stream);
          final int w = reader.getWidth(0), h = reader.getHeight(0);
          if (Math.min(w, h) >= MIN_SIDE
              && (long) w * h <= MAX_PIXELS
              && List.of("JPEG", "PNG").contains(reader.getFormatName().toUpperCase(Locale.ROOT))) {
            final var param = reader.getDefaultReadParam();
            final int step = Math.max(1, Math.max(w, h) / DECODE_SIDE);
            param.setSourceSubsampling(step, step, 0, 0);
            return reader.read(0, param);
          }
        } finally {
          reader.dispose();
        }
      }
    } catch (final javax.imageio.IIOException ignored) {
      // Скрываем детали ошибки декодирования от клиента.
    }
    throw new ImageFailure(
        true,
        "Нужен снимок JPEG или PNG, от %d пикселей до %d Мп."
            .formatted(MIN_SIDE, MAX_PIXELS / 1_000_000));
  }
}
