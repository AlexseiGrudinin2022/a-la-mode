package ru.lookbook.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/** Закрытый адрес файла и параметры проверки. Срок очистки назначает PostgreSQL. */
@Table("stored_files")
public record StoredFile(
    long ownerId, String bucket, @Id String objectKey, String checksum, int bytes,
    @Column("discard_after") Instant deadline) {
  public StoredFile(
      final long ownerId, final String bucket, final String key, final String checksum, final int bytes) {
    this(ownerId, bucket, key, checksum, bytes, null);
  }
}
