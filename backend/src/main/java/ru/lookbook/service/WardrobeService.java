package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Dto.Edit;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.dto.Dto.Page;
import ru.lookbook.entity.Garment;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.LookRepository;

/** Управляет жизненным циклом вещей и изоляцией гардеробов. */
@RequiredArgsConstructor
@Service
@Transactional
public class WardrobeService {
  private final GarmentRepository garments;
  private final LookRepository looks;

  private final PhotoHistoryService history;
  private final DraftService drafts;
  private final ApiMapper mapper;
  private final FolderService categories;

  /** Отбирает вещи для страницы гардероба и вычисляет общее число. */
  @Transactional(readOnly = true)
  public Page page(boolean demo, int page, int size) {
    if (page < 0 || size < 1 || size > Limits.PAGE_SIZE) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Укажите страницу от 0 и размер от 1 до %d.".formatted(Limits.PAGE_SIZE));
    }
    var result =
        garments.findByOwnerIdAndDemoOrderByIdDesc(
            CurrentUser.id(), demo, PageRequest.of(page, size));
    return new Page(result.map(mapper::item).getContent(), result.getTotalElements());
  }

  /** Получает все вещи пользователя для выбранного режима. */
  @Transactional(readOnly = true)
  public List<Item> all(boolean demo) {
    return garments.findByOwnerIdAndDemoOrderByIdAsc(CurrentUser.id(), demo).stream()
        .map(mapper::item)
        .toList();
  }

  /** Проверяет принадлежность вещи текущему пользователю. */
  private Garment find(long id) {
    return garments
        .findByIdAndOwnerId(id, CurrentUser.id())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Вещь уже удалена."));
  }

  /** Сохраняет одну вещь из черновика. */
  public Item create(Edit edit) {
    return insert(edit, drafts.draft(edit.draft()), false, CurrentUser.id());
  }

  /** Сохраняет выбранный набор вещей в одной транзакции. */
  public List<Item> createBatch(List<Edit> edits) {
    if (edits.stream().map(Edit::draft).distinct().count() != edits.size()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "У каждой вещи должно быть своё фото.");
    }
    return edits.stream().map(this::create).toList();
  }

  /** Связывает новую карточку со снимком и владельцем. */
  Item insert(Edit edit, byte[] image, boolean demo, long ownerId) {
    categories.checkAssignment(edit.categoryId());
    var photoId = history.create(ownerId, image);
    var garment = new Garment();
    mapper.update(edit, garment);
    garment.setPresentation(CatalogViewService.choice(edit.kind(), edit.presentation(), demo));
    garment.setName(edit.name().strip());
    garment.setPhotoId(photoId);
    garment.setDemo(demo);
    garment.setOwnerId(ownerId);
    return mapper.item(garments.save(garment));
  }

  /** Обновляет данные вещи и при необходимости заменяет фотографию. */
  public Item update(long id, Edit edit) {
    var garment = find(id);
    if (garment.isDemo() && edit.draft() != null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Фотографии сохраняются в личный гардероб.");
    }
    categories.checkAssignment(edit.categoryId());
    var presentation =
        edit.presentation() == null && edit.kind() == garment.getKind()
            ? garment.getPresentation()
            : edit.presentation();
    mapper.update(edit, garment);
    garment.setPresentation(CatalogViewService.choice(edit.kind(), presentation, garment.isDemo()));
    garment.setName(edit.name().strip());
    if (edit.draft() != null) {
      history.replace(garment.getPhotoId(), drafts.draft(edit.draft()));
    }
    return mapper.item(garment);
  }

  /** Изменяет отметку избранного у собственной вещи. */
  public Item favorite(long id, boolean value) {
    var garment = find(id);
    garment.setFavorite(value);
    return mapper.item(garment);
  }

  /** Удаляет вещь и обрабатывает связанные фотографии и образы. */
  public void delete(long id) {
    var garment = find(id);
    looks.deleteAll(looks.containing(CurrentUser.id(), id));
    looks.flush();
    garments.delete(garment);
    garments.flush();
    history.delete(garment.getPhotoId());
  }
}
