package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Файл владельца в закрытом хранилище с постоянным адресом и проверенными метаданными. */
@Entity
@Table(name = "stored_files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class StoredFile {
  @Id private UUID id;
  private long ownerId;
  private String purpose;
  private String bucket;
  private String objectKey;
  private String mediaType;
  private long byteSize;
  private Instant createdAt;
}
