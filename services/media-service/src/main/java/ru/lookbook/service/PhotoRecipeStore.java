package ru.lookbook.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.entity.RecipeIndex;
import ru.lookbook.repository.RecipeRepository;

/** Согласует версии и содержимое личных сценариев в PostgreSQL и MinIO. */
@Service
@RequiredArgsConstructor
class PhotoRecipeStore {
  static final int CAPACITY = 128;
  private static final int MAX_BYTES = 5 * 1024 * 1024;

  private static final String PREFIX = "recipes/v" + PhotoRecipe.VERSION;
  private final RecipeRepository index;
  private final UserFileService files;
  private final ObjectMapper json;

  /** Учитывает режим, размер и декодированные пиксели, исключая имя файла и метаданные. */
  String fingerprint(final BufferedImage image, final Mode mode) {
    final var digest = digest();
    final int w = image.getWidth(), h = image.getHeight();
    digest.update(mode.name().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    digest.update(ByteBuffer.allocate(2 * Integer.BYTES).putInt(w).putInt(h).array());
    final int[] row = new int[w];
    final var buffer = ByteBuffer.allocate(w * Integer.BYTES);
    for (int y = 0; y < h; y++) {
      image.getRGB(0, y, w, 1, row, 0, w);
      buffer.asIntBuffer().put(row);
      digest.update(buffer.array());
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  Mono<RecipeIndex> exact(final long owner, final String fingerprint) {
    return index.find(owner, fingerprint).singleOrEmpty();
  }

  Mono<List<RecipeIndex>> templates(final long owner) {
    return index.find(owner, null).collectList();
  }

  Mono<PhotoRecipe> load(final long owner, final RecipeIndex entry, final Mode mode) {
    return files
        .read(owner, entry.getFile())
        .publishOn(Schedulers.boundedElastic())
        .mapNotNull(bytes -> unpack(bytes, entry, mode));
  }

  @lombok.SneakyThrows(IOException.class)
  private PhotoRecipe unpack(final byte[] bytes, final RecipeIndex entry, final Mode mode) {
    try (var input = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
      final var plain = input.readNBytes(MAX_BYTES + 1);
      if (plain.length > MAX_BYTES) {
        throw new IOException("Превышен размер сценария");
      }
      final PhotoRecipe recipe =
          json.readerFor(PhotoRecipe.class)
              .with(
                  DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                  DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .readValue(plain);
      if (recipe.mode() != mode || !entry.getFingerprint().equals(recipe.fingerprint())) {
        throw new IOException("Сценарий другого снимка");
      }
      return recipe;
    }
  }

  /** Замещает испорченные записи, ограничивает число сценариев владельца и очищает старые файлы. */
  Mono<Void> save(final long owner, final PhotoRecipe recipe, final String signature) {
    return Mono.fromCallable(() -> pack(recipe))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(bytes -> files.write(owner, PREFIX, ".json.gz", "application/gzip", bytes))
        .flatMap(
            file ->
                index.save(
                    owner,
                    new RecipeIndex(
                        file, recipe.fingerprint(), signature, recipe.steps().getFirst().kind()),
                    CAPACITY));
  }

  private byte[] pack(final PhotoRecipe recipe) throws IOException {
    final var buffer = new ByteArrayOutputStream();
    try (var gzip = new GZIPOutputStream(buffer)) {
      gzip.write(json.writeValueAsBytes(recipe));
    }

    return buffer.toByteArray();
  }

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (final NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
