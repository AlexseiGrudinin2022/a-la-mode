package ru.lookbook.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;

/** Проверяет сочетание вида одежды и шаблона. */
@lombok.experimental.UtilityClass
class PresentationPolicy {
  /** Выбирает совместимый силуэт по виду вещи и настройке отображения. */
  static Presentation choice(final Kind kind, final Presentation selected, final boolean demo) {
    if (demo) {
      return Presentation.PHOTO;
    }
    if (selected == null) {
      return kind == Kind.HOODIE ? Presentation.AUTO : Presentation.PHOTO;
    }
    if (selected == Presentation.PHOTO) {
      return Presentation.PHOTO;
    }
    final boolean allowed =
        switch (kind) {
          case HOODIE ->
              selected == Presentation.AUTO
                  || selected == Presentation.PULLOVER
                  || selected == Presentation.ZIP
                  || selected == Presentation.CREW;
          case KNIT -> selected == Presentation.CREW;
          case TEE -> selected == Presentation.TEE;
          case JACKET -> selected == Presentation.ZIP;
          default -> false;
        };
    if (!allowed) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Выберите фасон для этого типа одежды.");
    }
    return selected;
  }
}
