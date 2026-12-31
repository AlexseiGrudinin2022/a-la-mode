package ru.lookbook.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.relational.core.mapping.Table;
import ru.lookbook.dto.Catalog.Kind;

/** Индекс сценария. Поля файла читаются из stored_files и не дублируются при записи. */
@Table("photo_recipes")
public record RecipeIndex(
    @Id Long id,
    long ownerId,
    int version,
    String fingerprint,
    String objectKey,
    String silhouette,
    Kind kind,
    @ReadOnlyProperty String bucket,
    @ReadOnlyProperty String checksum,
    @ReadOnlyProperty int bytes) {

  public RecipeIndex(
      final StoredFile file, final int version, final String fingerprint, final String silhouette, final Kind kind) {
    this(null, file.ownerId(), version, fingerprint, file.objectKey(), silhouette, kind,
        file.bucket(), file.checksum(), file.bytes());
  }

  public StoredFile file() {
    return new StoredFile(ownerId, bucket, objectKey, checksum, bytes);
  }
}
