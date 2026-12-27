package ru.lookbook.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ru.lookbook.dto.Catalog.Kind;

/** Индекс файла сценария. Признаки силуэта есть только у проверенных одиночных вещей. */
@Entity
@Table(name = "photo_recipes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class RecipeIndex {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private long ownerId;

  @OneToOne
  @JoinColumn(name = "file_id")
  private StoredFile file;

  private int version;
  private String fingerprint;
  private String checksum;

  @Column(length = 512)
  private String silhouette;

  @Enumerated(EnumType.STRING)
  private Kind kind;
}
