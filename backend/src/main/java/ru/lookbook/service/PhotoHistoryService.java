package ru.lookbook.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Photo;
import ru.lookbook.entity.PhotoVersion;
import ru.lookbook.repository.PhotoRepository;
import ru.lookbook.repository.PhotoVersionRepository;

/**
 * Ведёт последовательность версий снимка. Каждая запись связывает фото с отдельным файлом
 * владельца.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PhotoHistoryService {
  private static final int FIRST = 1;
  private final PhotoRepository photos;
  private final PhotoVersionRepository versions;
  private final ImageStorageService storage;

  /** Создаёт постоянную ссылку, используемую карточкой и образами. */
  @Transactional
  UUID create(long ownerId, byte[] content) {
    var photo = photos.save(new Photo(UUID.randomUUID(), ownerId));
    add(photo, FIRST, content, false);
    return photo.getId();
  }

  /** Сохраняет новую версию, не меняя идентификатор фотографии в гардеробе. */
  @Transactional
  void replace(UUID id, byte[] content) {
    var photo = lock(id);
    add(photo, Math.incrementExact(latest(id).getRevision()), content, false);
  }

  /** Импортирует уже существующее фото и сохраняет исходный идентификатор. */
  @Transactional
  void initialize(Photo photo, byte[] content) {
    add(photo, FIRST, content, true);
  }

  /** Записывает очередной неизменяемый файл в той же транзакции, что и запись истории. */
  private void add(Photo photo, int revision, byte[] content, boolean imported) {
    var file = storage.write(photo.getOwnerId(), photo.getId(), revision, content);
    versions.save(new PhotoVersion(photo, revision, imported, file));
  }

  /** Возвращает информацию о сохранениях от последнего к первому. */
  public List<Dto.Revision> list(UUID id) {
    var history = owned(id);
    if (history.isEmpty()) {
      throw missing();
    }
    return history.stream()
        .map(v -> new Dto.Revision(v.getRevision(), v.getFile().getCreatedAt(), v.isImported()))
        .toList();
  }

  /** Загружает только актуальный файл, используя индекс по идентификатору и номеру версии. */
  Dto.Image current(UUID id) {
    return storage.read(latest(id).getFile());
  }

  /** Загружает конкретную редакцию снимка текущего пользователя. */
  public Dto.Image image(UUID id, int revision) {
    var version =
        versions
            .findByPhotoIdAndOwnerIdAndRevision(id, CurrentUser.id(), revision)
            .orElseThrow(this::missing);
    return storage.read(version.getFile());
  }

  /** Удаляет все версии с их файлами при удалении вещи. */
  @Transactional
  void delete(UUID id) {
    var photo = lock(id);
    var all = owned(id);
    versions.deleteAll(all);
    versions.flush();
    all.forEach(version -> storage.delete(version.getFile()));
    photos.delete(photo);
  }

  /** Блокирует изменение и удаление одной фотографии до завершения транзакции. */
  private Photo lock(UUID id) {
    return photos.findByIdAndOwnerId(id, CurrentUser.id()).orElseThrow(this::missing);
  }

  /** Находит видимую пользователю историю. */
  private List<PhotoVersion> owned(UUID id) {
    return versions.findByPhotoIdAndOwnerIdOrderByRevisionDesc(id, CurrentUser.id());
  }

  /** Выбирает версию с наибольшим номером только в рамках текущей учётной записи. */
  private PhotoVersion latest(UUID id) {
    return versions
        .findFirstByPhotoIdAndOwnerIdOrderByRevisionDesc(id, CurrentUser.id())
        .orElseThrow(this::missing);
  }

  /** Не раскрывает наличие чужого снимка. */
  private ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Нет фотографии.");
  }
}
