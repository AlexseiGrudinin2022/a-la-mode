package ru.lookbook.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.ImageFormat;
import ru.lookbook.entity.StoredFile;

/** Назначает формат и путь версии фотографии в хранилище владельца. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ImageStorageService {
  private static final String PHOTO_PATH = "photos/%s/v%d";
  private static final String PURPOSE = "GARMENT_PHOTO";
  private final UserFileService files;

  /** Читает изображение по сохранённому адресу после проверки прав в сервисе версий. */
  Dto.Image read(StoredFile file) {
    return new Dto.Image(files.read(file), file.getMediaType());
  }

  /** Загружает файл с уникальным ключом. При откате новая копия удаляется. */
  StoredFile write(long owner, UUID photoId, int revision, byte[] bytes) {
    var format = ImageFormat.of(bytes);
    var prefix = PHOTO_PATH.formatted(photoId, revision);
    return files.write(owner, PURPOSE, prefix, format.suffix, format.mediaType, bytes);
  }

  /** Читает адрес старой установки и откладывает очистку до успешной фиксации новой версии. */
  byte[] migrate(String oldKey) {
    return files.migrate(oldKey);
  }

  /** Удаляет запись реестра и ставит очистку связанного объекта в очередь. */
  void delete(StoredFile file) {
    files.delete(file);
  }
}
