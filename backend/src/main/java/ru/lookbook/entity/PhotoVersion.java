package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Номер версии сопоставляет снимок и файл. Составные внешние ключи проверяют совпадение владельца.
 */
@Entity
@Table(name = "photo_versions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PhotoVersion {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private long ownerId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "photo_id")
  private Photo photo;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "file_id")
  private StoredFile file;

  private int revision;
  private boolean imported;

  /** Формирует связь новой версии с файлом и владельцем снимка. */
  public PhotoVersion(Photo photo, int revision, boolean imported, StoredFile file) {
    this.photo = photo;
    this.ownerId = photo.getOwnerId();
    this.revision = revision;
    this.imported = imported;
    this.file = file;
  }
}
