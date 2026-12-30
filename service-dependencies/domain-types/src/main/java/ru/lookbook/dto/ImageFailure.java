package ru.lookbook.dto;

/** Неподдерживаемый файл или недостаточная различимость объекта. */
public final class ImageFailure extends RuntimeException {
  @lombok.Getter private final boolean malformed;

  public ImageFailure(final boolean malformed, final String message) {
    super(message);
    this.malformed = malformed;
  }
}
