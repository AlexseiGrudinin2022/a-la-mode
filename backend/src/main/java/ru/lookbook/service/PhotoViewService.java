package ru.lookbook.service;

import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;

/** Выдаёт исходное или оформленное изображение с проверкой доступа владельца. */
@RequiredArgsConstructor
@Service
public class PhotoViewService {
  private final DraftService drafts;
  private final PhotoHistoryService history;
  private final CatalogViewService catalog;

  /** Показывает оформленный черновик без сохранения новой версии. */
  public Dto.Image draftView(UUID id, Presentation view) throws IOException {
    return catalog.render(new Dto.Image(drafts.draft(id), MediaType.IMAGE_JPEG_VALUE), view);
  }

  /** Применяет выбранный способ отображения к снимку. */
  public Dto.Image view(UUID id, Presentation view) throws IOException {
    return catalog.render(read(id), view);
  }

  /** Получает оригинал через метаданные фотографии. */
  public Dto.Image read(UUID id) {
    return history.current(id);
  }
}
