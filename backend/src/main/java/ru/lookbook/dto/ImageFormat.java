package ru.lookbook.dto;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;

/** Связывает формат сохранённого снимка с расширением и типом содержимого. */
@RequiredArgsConstructor
public enum ImageFormat {
  PNG(".png", MediaType.IMAGE_PNG_VALUE),
  JPEG(".jpg", MediaType.IMAGE_JPEG_VALUE);

  private static final byte PNG_SIGNATURE = (byte) 0x89;
  public final String suffix;
  public final String mediaType;

  /** Определяет формат по первому байту уже обработанного изображения JPEG или PNG. */
  public static ImageFormat of(byte[] bytes) {
    return bytes[0] == PNG_SIGNATURE ? PNG : JPEG;
  }
}
