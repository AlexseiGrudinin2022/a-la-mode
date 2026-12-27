package ru.lookbook.service;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.ImageFormat;
import ru.lookbook.entity.StoredFile;
import ru.lookbook.repository.ObjectRepository;
import ru.lookbook.repository.StoredFileRepository;

/** Сохраняет файлы по адресам владельца и сверяет данные MinIO до записи в реестр. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ImageStorageService {
  private static final String PHOTO_PATH = "users/%d/photos/%s/v%d/%s%s";
  private static final String PURPOSE = "GARMENT_PHOTO";
  private final ObjectRepository objects;
  private final StoredFileRepository files;
  private final ObjectCleanupService cleanup;
  private final String bucket;

  /** Принимает имя закрытого бакета из конфигурации сервера. */
  public ImageStorageService(
      ObjectRepository objects,
      StoredFileRepository files,
      ObjectCleanupService cleanup,
      @Value("${storage.bucket:wardrobe}") String bucket) {
    this.objects = objects;
    this.files = files;
    this.cleanup = cleanup;
    this.bucket = bucket;
  }

  /** Читает изображение по сохранённому адресу после проверки прав в сервисе версий. */
  Dto.Image read(StoredFile file) {
    return new Dto.Image(objects.read(file.getBucket(), file.getObjectKey()), file.getMediaType());
  }

  /** Загружает файл с уникальным ключом. При откате новая копия удаляется. */
  StoredFile write(long owner, UUID photoId, int revision, byte[] bytes) {
    var format = ImageFormat.of(bytes);
    var id = UUID.randomUUID();
    var key = PHOTO_PATH.formatted(owner, photoId, revision, id, format.suffix);
    cleanup.track(bucket, key);
    objects.put(bucket, key, bytes);
    if (!Arrays.equals(bytes, objects.read(bucket, key))) {
      throw new IllegalStateException("Данные MinIO отличаются от исходного файла");
    }
    return files.save(
        new StoredFile(
            id, owner, PURPOSE, bucket, key, format.mediaType, bytes.length, Instant.now()));
  }

  /** Читает адрес старой установки и откладывает очистку до успешной фиксации новой версии. */
  byte[] migrate(String oldKey) {
    byte[] content = objects.read(bucket, oldKey);
    cleanup.enqueue(bucket, oldKey);
    return content;
  }

  /** Удаляет запись реестра и ставит очистку связанного объекта в очередь. */
  void delete(StoredFile file) {
    cleanup.enqueue(file.getBucket(), file.getObjectKey());
    files.delete(file);
  }
}
