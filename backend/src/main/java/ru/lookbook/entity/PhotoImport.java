package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;

/** Очередь переноса прежних ключей MinIO и снимков из двоичного поля PostgreSQL. */
@Entity
@Table(name = "photo_imports")
@Getter
public class PhotoImport {
  @Id private UUID photoId;
  private String objectKey;
  private byte[] content;
}
