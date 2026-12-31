package ru.lookbook.entity;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** Данные снимка для добавления версии. */
public record Version(UUID photo, String mediaType, StoredFile file) {
  /** Для списка версий достаточно номера и даты, без адреса и контрольной суммы объекта. */
  public record Summary(int number, Instant savedAt) {}

  /** Представление photo_history даёт версию и данные объекта за одно обращение к PostgreSQL. */
  @Table("photo_history")
  public record Snapshot(
      @Id String objectKey,
      UUID photoId,
      long ownerId,
      int number,
      String mediaType,
      String bucket,
      String checksum,
      int bytes) {
    public StoredFile file() {
      return new StoredFile(ownerId, bucket, objectKey, checksum, bytes);
    }
  }
}
