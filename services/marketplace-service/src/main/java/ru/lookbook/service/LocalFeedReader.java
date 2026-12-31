package ru.lookbook.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Читает поставляемый на сервер файл целиком с тем же лимитом размера, что и у HTTP-источников. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LocalFeedReader {
  static final int MAX_BYTES = 4 * 1024 * 1024;

  static Mono<String> read(final Path path, final int limit) {
    return Mono.fromCallable(() -> load(path, limit)).subscribeOn(Schedulers.boundedElastic());
  }

  private static String load(final Path path, final int limit) throws IOException {
    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
      throw new IOException("Ожидается обычный файл каталога.");
    }
    try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
      final var data = input.readNBytes(limit + 1);
      if (data.length == 0 || data.length > limit) {
        throw new IOException("Недопустимый размер файла каталога.");
      }
      return new String(data, StandardCharsets.UTF_8);
    }
  }
}
