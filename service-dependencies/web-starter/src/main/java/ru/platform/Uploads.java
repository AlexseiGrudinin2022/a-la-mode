package ru.platform;

import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.codec.multipart.Part;
import reactor.core.publisher.Mono;

/** Ограничивает размер входного файла и освобождает буфер даже при ошибке. */
@lombok.experimental.UtilityClass
public class Uploads {
  public Mono<byte[]> bytes(Part part) {
    return DataBufferUtils.join(part.content(), 12 * 1024 * 1024)
        .map(
            buffer -> {
              try {
                byte[] bytes = new byte[buffer.readableByteCount()];
                buffer.read(bytes);
                return bytes;
              } finally {
                DataBufferUtils.release(buffer);
              }
            })
        .defaultIfEmpty(new byte[0]);
  }
}
