package ru.lookbook.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Catalog.Style;

/** Представляет вещь владельца со ссылкой на снимок и выбранным оформлением. */
@Getter
@Setter
@Entity
@Table(name = "garments")
public class Garment {
  @Setter(AccessLevel.NONE)
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private long ownerId;

  private String name;

  @Enumerated(EnumType.STRING)
  private Kind kind;

  @Enumerated(EnumType.STRING)
  private Color color;

  @Enumerated(EnumType.STRING)
  private Style style;

  @Enumerated(EnumType.STRING)
  private Presentation presentation;

  private String categoryId;

  private boolean favorite;
  private boolean demo;
  private UUID photoId;
}
