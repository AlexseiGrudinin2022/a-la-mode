package ru.lookbook.service;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Единая проверка размеров и прореживание пикселей по обе стороны REST. */
@Service
class PhotoDecoder {
  private static final int MIN_SIDE = 64, MAX_PIXELS = 16_000_000, DECODE_SIDE = 1200;

  /** Проверяет формат и габариты до декодирования, уменьшая крупные снимки. */
  BufferedImage decode(byte[] file) throws IOException {
    try (var input = new java.io.ByteArrayInputStream(file);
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
