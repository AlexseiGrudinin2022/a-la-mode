package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Задание на удаление одного объекта после успешной фиксации изменений. */
@Entity
@Table(name = "pending_deletions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PendingDeletion {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String bucket;
  private String objectKey;

  /** Сохраняет точный адрес объекта на случай перезапуска процесса. */
  public PendingDeletion(String bucket, String objectKey) {
    this.bucket = bucket;
    this.objectKey = objectKey;
  }
}
