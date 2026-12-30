package ru.lookbook.entity;

/** Индекс сценария. Сами маски хранятся только в MinIO. */
@lombok.Value
public class RecipeIndex {
  StoredFile file;
  String fingerprint;
  String silhouette;
  ru.lookbook.dto.Catalog.Kind kind;
}
