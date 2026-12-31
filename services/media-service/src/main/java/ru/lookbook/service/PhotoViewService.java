package ru.lookbook.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;

/** Обработка для редактора и коллажа с проверкой владельца каждого снимка. */
@Service
@RequiredArgsConstructor
public class PhotoViewService {
  private final DraftService drafts;
  private final PhotoHistoryService history;
  private final CatalogViewService catalog;

  public Mono<Dto.Image> draftView(final long owner, final UUID id, final Presentation view) {
    return render(new Dto.Image(drafts.draft(owner, id), "image/jpeg"), view);
  }

  public Mono<Dto.Image> view(final long owner, final UUID id, final Presentation view) {
    return history.image(owner, id, null).flatMap(image -> render(image, view));
  }

  private Mono<Dto.Image> render(final Dto.Image image, final Presentation view) {
    if (view == null || view == Presentation.PHOTO) {
      return Mono.just(image);
    }
    return Mono.fromCallable(() -> catalog.render(image, view))
        .subscribeOn(Schedulers.boundedElastic());
  }

  public Mono<List<byte[]>> images(final long owner, final List<Dto.Item> items) {
    if (items.size() > ru.lookbook.config.Limits.LOOK_ITEMS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    return Flux.fromIterable(items)
        .flatMapSequential(i -> view(owner, i.photoId(), i.presentation()), 2)
        .map(Dto.Image::data)
        .collectList();
  }
}
