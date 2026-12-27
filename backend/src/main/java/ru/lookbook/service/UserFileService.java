package ru.lookbook.service;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.lookbook.entity.StoredFile;
import ru.lookbook.repository.ObjectRepository;
import ru.lookbook.repository.StoredFileRepository;

/** Сохраняет файлы по адресам владельца и сверяет данные MinIO до записи в реестр. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class UserFileService {
  private final ObjectRepository objects;
  private final StoredFileRepository files;
  private final ObjectCleanupService cleanup;
  private final String bucket;

  /** Принимает имя закрытого бакета из конфигурации сервера. */
  public UserFileService(
      ObjectRepository objects,
      StoredFileRepository files,
      ObjectCleanupService cleanup,
      @Value("${storage.bucket:wardrobe}") String bucket) {
    this.objects = objects;
    this.files = files;
    this.cleanup = cleanup;
    this.bucket = bucket;
  }

  /** Записывает под уникальным ключом, проверяет содержимое и регистрирует файл. */
  StoredFile write(long owner, String purpose, String prefix, String suffix, String mediaType, byte[] bytes) {
    var id = UUID.randomUUID();
    var key = "users/" + owner + "/" + prefix + "/" + id + suffix;
    cleanup.track(bucket, key);
    objects.put(bucket, key, bytes, mediaType);
    if (!Arrays.equals(bytes, objects.read(bucket, key, bytes.length + 1))) {
      throw new IllegalStateException("Данные MinIO отличаются от исходного файла");
    }
    return files.save(
        new StoredFile(
            id, owner, purpose, bucket, key, mediaType, bytes.length, Instant.now()));
  }

  /** Учитывает длину из реестра и обнаруживает лишние байты в объекте. */
  byte[] read(StoredFile file) {
    var limit = Math.toIntExact(file.getByteSize()) + 1;
    return objects.read(file.getBucket(), file.getObjectKey(), limit);
  }

  /** Читает старый объект до переноса в реестр. Удаление выполняется после фиксации транзакции. */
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
