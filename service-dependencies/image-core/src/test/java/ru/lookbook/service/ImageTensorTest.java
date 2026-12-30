package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

/** Проверяет преобразование исходных пикселей перед распознаванием и показом карточек. */
class ImageTensorTest {
  @Test
  void canvasPreservesPaddingAndCompositesTransparentPixelsOnWhite() {
    final var image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
    image.setRGB(0, 0, Color.RED.getRGB());

    final var canvas = ImageTensor.canvas(image, 4, new Rectangle(1, 1, 2, 1), Color.GRAY);

    assertThat(canvas.getRGB(0, 0)).isEqualTo(Color.GRAY.getRGB());
    assertThat(canvas.getRGB(1, 1)).isEqualTo(Color.RED.getRGB());
    assertThat(canvas.getRGB(2, 1)).isEqualTo(Color.WHITE.getRGB());
    assertThat(image.getRGB(1, 0)).isZero();
  }

  @Test
  void paperRequiresAllThreeChannelsToReachTheThreshold() {
    assertThat(ImageTensor.paper(0xf4f4f4)).isTrue();
    assertThat(ImageTensor.paper(0xf3ffff)).isFalse();
    assertThat(ImageTensor.paper(0xfff3ff)).isFalse();
    assertThat(ImageTensor.paper(0xfffff3)).isFalse();
  }
}
