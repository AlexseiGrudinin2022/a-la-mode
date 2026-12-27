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
import org.springframework.transaction.annotation.Transactional;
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
  private static final String PURPOSE = "PHOTO_RECIPE";
  private static final String PREFIX = "recipes/v" + PhotoRecipe.VERSION;
  private final RecipeRepository index;
  private final UserFileService files;
  private final ObjectMapper json;

  /** Учитывает режим, размер и декодированные пиксели, исключая имя файла и метаданные. */
  String fingerprint(BufferedImage image, Mode mode) {
    var digest = digest();
    int w = image.getWidth(), h = image.getHeight();
    digest.update(mode.name().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    digest.update(ByteBuffer.allocate(2 * Integer.BYTES).putInt(w).putInt(h).array());
    int[] row = new int[w];
    var buffer = ByteBuffer.allocate(w * Integer.BYTES);
    for (int y = 0; y < h; y++) {
      image.getRGB(0, y, w, 1, row, 0, w);
      buffer.asIntBuffer().put(row);
      digest.update(buffer.array());
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  /** Находит обработанный кадр в текущей версии алгоритма. */
  RecipeIndex exact(String fingerprint) {
    return index.findByOwnerIdAndVersionAndFingerprint(
        CurrentUser.id(), PhotoRecipe.VERSION, fingerprint).orElse(null);
  }

  /** Возвращает признаки доступных шаблонов без скачивания всех сценариев. */
  List<RecipeIndex> templates() {
    return index.findByOwnerIdAndVersionAndSilhouetteIsNotNull(CurrentUser.id(), PhotoRecipe.VERSION);
  }

  /** Проверяет целостность архива до распаковки, затем формат и назначение команд. */
  @Transactional(readOnly = true)
  public PhotoRecipe load(RecipeIndex entry, Mode mode) throws IOException {
    var file = entry.getFile();
    long owner = CurrentUser.id();
    if (entry.getOwnerId() != owner || file.getOwnerId() != owner || !PURPOSE.equals(file.getPurpose())
        || file.getByteSize() > MAX_BYTES || entry.getVersion() != PhotoRecipe.VERSION) {
      throw new IOException("Недоступный сценарий");
    }
    var bytes = files.read(file);
    if (bytes == null || bytes.length != file.getByteSize() || !checksum(bytes).equals(entry.getChecksum())) {
      throw new IOException("Повреждённый архив сценария");
    }
    try (var input = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
      var plain = input.readNBytes(MAX_BYTES + 1);
      if (plain.length > MAX_BYTES) {
        throw new IOException("Превышен размер сценария");
      }
      PhotoRecipe recipe = json.readerFor(PhotoRecipe.class)
          .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .readValue(plain);
      if (recipe.mode() != mode || !entry.getFingerprint().equals(recipe.fingerprint())) {
        throw new IOException("Сценарий другого снимка");
      }
      return recipe;
    }
  }

  /** Замещает испорченные записи, ограничивает число сценариев владельца и очищает старые файлы. */
  @Transactional(rollbackFor = IOException.class)
  public void save(PhotoRecipe recipe, String signature) throws IOException {
    long owner = CurrentUser.id();
    var buffer = new ByteArrayOutputStream();
    try (var gzip = new GZIPOutputStream(buffer)) {
      gzip.write(json.writeValueAsBytes(recipe));
    }
    var bytes = buffer.toByteArray();
    int retained = 0;
    for (var old : index.findByOwnerIdOrderByIdDesc(owner)) {
      if (old.getVersion() != PhotoRecipe.VERSION || old.getFingerprint().equals(recipe.fingerprint())
          || retained >= CAPACITY - 1) {
        index.delete(old);
        files.delete(old.getFile());
      } else {
        retained++;
      }
    }
    index.flush();
    var file = files.write(owner, PURPOSE, PREFIX, ".json.gz", "application/gzip", bytes);
    var kind = signature == null ? null : recipe.steps().getFirst().kind();
    index.save(new RecipeIndex(null, owner, file, recipe.version(), recipe.fingerprint(),
        checksum(bytes), signature, kind));
  }

  private static String checksum(byte[] bytes) {
    return HexFormat.of().formatHex(digest().digest(bytes));
  }

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
