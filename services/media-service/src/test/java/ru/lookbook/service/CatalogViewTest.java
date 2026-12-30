package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;

class CatalogViewTest {
  @Test
  void tracksLongOffCenterZipButNotAShortPrint() {
    final var cloth = new int[320 * 320];
    Arrays.fill(cloth, 0x999999);
    for (int y = 85; y < 136; y++) {
      cloth[320 * y + 122] = 0x191919;
    }
    assertThat(CatalogViewService.hasZip(cloth)).isFalse();
    for (int y = 85; y < 284; y++) {
      cloth[320 * y + 122 + y / 14] = 0x191919;
    }
    assertThat(CatalogViewService.hasZip(cloth)).isTrue();
  }

  @Test
  void checksViewAgainstKind() {
    assertThat(PresentationPolicy.choice(Kind.HOODIE, null, false)).isEqualTo(Presentation.AUTO);
    assertThat(PresentationPolicy.choice(Kind.HOODIE, Presentation.PHOTO, false))
        .isEqualTo(Presentation.PHOTO);
    assertThat(PresentationPolicy.choice(Kind.TEE, null, false)).isEqualTo(Presentation.PHOTO);
    assertThatThrownBy(() -> PresentationPolicy.choice(Kind.JEANS, Presentation.ZIP, false))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void rendersFrontWithOriginalHueAndPreservesSource() throws Exception {
    final var service = new CatalogViewService();
    final var src = new BufferedImage(800, 800, BufferedImage.TYPE_INT_RGB);
    final var g = src.createGraphics();
    g.setColor(java.awt.Color.WHITE);
    g.fillRect(0, 0, 800, 800);
    g.setColor(new java.awt.Color(207, 89, 28));
    g.fillRect(130, 100, 470, 610);
    g.dispose();
    final var bytes = new ByteArrayOutputStream();
    ImageIO.write(src, "png", bytes);
    final var input = new Dto.Image(bytes.toByteArray(), "image/png");
    assertThat(service.render(input, Presentation.PHOTO)).isSameAs(input);
    assertThat(service.render(input, Presentation.AUTO).data())
        .isEqualTo(service.render(input, Presentation.PULLOVER).data());
    for (final var shape :
        java.util.List.of(
            Presentation.PULLOVER, Presentation.ZIP, Presentation.TEE, Presentation.CREW)) {
      final var result = service.render(input, shape);
      final var image = ImageIO.read(new ByteArrayInputStream(result.data()));
      assertThat(image.getWidth()).isEqualTo(800);
      assertThat(image.getHeight()).isEqualTo(800);
      assertThat(image.getRGB(0, 0) & 255).isGreaterThan(248);
      final int pixel = image.getRGB(349, 438);
      assertThat((pixel >> 16 & 255) - (pixel & 255)).isGreaterThan(90);
    }
    assertThat(input.data()).isEqualTo(bytes.toByteArray());
  }
}
