package ru.lookbook.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.SplittableRandom;
import javax.imageio.ImageIO;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Dto;

/** Создаёт фронтальный вид вещи по силуэту и образцу ткани, сохраняя исходный снимок. */
@Service
public class CatalogViewService {
  private static final String TEMPLATES = "catalog/fronts.png";
  private static final int RIDGE_OFFSET = 12, MIN_RIDGE = 64, MIN_ZIP = 148;
  private static final int SIDE = ImageTensor.CARD_SIDE, SAMPLE = 320;
  private final EnumMap<Presentation, int[]> forms = new EnumMap<>(Presentation.class);

  public CatalogViewService() throws IOException {
    try (var in = new ClassPathResource(TEMPLATES).getInputStream()) {
      var atlas = ImageIO.read(in);
      int cell = atlas.getWidth() / 2;
      if (cell < 400 || atlas.getHeight() != atlas.getWidth()) {
        throw new IOException("Unexpected garment atlas");
      }
      Presentation[] layout = {
        Presentation.ZIP, Presentation.PULLOVER, Presentation.CREW, Presentation.TEE
      };
      for (int i = 0; i < layout.length; i++) {
        var crop = atlas.getSubimage(i % 2 * cell, i / 2 * cell, cell, cell);
        var image = ImageTensor.scale(crop, SIDE, SIDE);
        forms.put(layout[i], image.getRGB(0, 0, SIDE, SIDE, null, 0, SIDE));
      }
    }
  }

  /** Выбирает совместимый силуэт по виду вещи и настройке отображения. */
  static Presentation choice(Kind kind, Presentation selected, boolean demo) {
    if (demo) {
      return Presentation.PHOTO;
    }
    if (selected == null) {
      return kind == Kind.HOODIE ? Presentation.AUTO : Presentation.PHOTO;
    }
    if (selected == Presentation.PHOTO) {
      return Presentation.PHOTO;
    }
    boolean allowed =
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

  /** Переносит цвет и фактуру на шаблон с сохранением теней и деталей. */
  public Dto.Image render(Dto.Image source, Presentation view) throws IOException {
    if (view == null || view == Presentation.PHOTO) {
      return source;
    }
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(source.data()));
    if (image == null) {
      throw new IOException("Cannot read garment");
    }
    var swatch = sample(image);
    if (swatch == null) {
      return source;
    }
    if (view == Presentation.AUTO) {
      view = hasZip(swatch) ? Presentation.ZIP : Presentation.PULLOVER;
    }
    var material = fabric(swatch);
    int[] form = forms.get(view);
    var result = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB);
    int[] out = new int[SIDE * SIDE];
    // Сохраняем исходную светотень при переносе цвета ткани на шаблон.
    int[] ramp = new int[256];
    for (int light = 0; light < 256; light++) {
      int color = 0;
      for (int c = 0; c < 3; c++) {
        int channel = material.rgb[c];
        double tone = channel * Math.pow(light / 157.0, .95);
        if (light > 157) {
          double gain = (light - 157) / 98.;
          tone = channel + gain * Math.min(255 - channel, channel * .5 + 55);
        }
        color |= Math.clamp((int) Math.round(tone), 0, 243) << (16 - 8 * c);
      }
      ramp[light] = color;
    }
    for (int i = 0; i < out.length; i++) {
      int light = lum(form[i]);
      if (light >= 245) {
        out[i] = 0xffffff;
        continue;
      }
      int x = i % SIDE, y = i / SIDE;
      int grain = material.grain[y % SAMPLE * SAMPLE + x % SAMPLE];
      int rgb = ramp[Math.clamp(light + grain, 0, 255)];
      if (view == Presentation.ZIP) {
        // Не перекрашиваем чёрную молнию и тонкие шнурки в цвет ткани.
        if (light < 74) {
          rgb = form[i];
        }
        if (material.accent != 0
            && light < 110
            && ((x >= 347 && x <= 361 && y >= 368 && y <= 394)
                || (x >= 443 && x <= 456 && y >= 353 && y <= 379))) {
          rgb = material.accent;
        }
      }
      if (light > 216) {
        rgb = blendWhite(rgb, (light - 216) / 29.);
      }
      out[i] = rgb;
    }
    result.setRGB(0, 0, SIDE, SIDE, out, 0, SIDE);
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(result, "jpg", bytes);
    return new Dto.Image(bytes.toByteArray(), "image/jpeg");
  }

  /** Смешивает цвет ткани с белым фоном на границе маски. */
  private static int blendWhite(int rgb, double amount) {
    int color = 0;
    for (int s = 0; s < 24; s += 8) {
      int v = rgb >> s & 255;
      color |= (int) Math.round(v + (255 - v) * amount) << s;
    }
    return color;
  }

  /** Вычисляет яркость пикселя по трём цветовым каналам. */
  private static int lum(int p) {
    return (77 * (p >> 16 & 255) + 150 * (p >> 8 & 255) + 29 * (p & 255)) >> 8;
  }

  // Отбрасываем точки за пределами основной маски.
  /** Выделяет основную область ткани без отдельных точек на краях. */
  private static int[] sample(BufferedImage source) {
    var small = ImageTensor.scale(source, SAMPLE, SAMPLE);
    int[] rgb = small.getRGB(0, 0, SAMPLE, SAMPLE, null, 0, SAMPLE);
    int[] rows = new int[SAMPLE], cols = new int[SAMPLE];
    for (int p = 0; p < rgb.length; p++) {
      if (!ImageTensor.paper(rgb[p])) {
        rows[p / SAMPLE]++;
        cols[p % SAMPLE]++;
      }
    }
    int l = 0, t = 0, r = SAMPLE - 1, b = SAMPLE - 1;
    while (l < r && cols[l] < 6) {
      l++;
    }
    while (l < r && cols[r] < 6) {
      r--;
    }
    while (t < b && rows[t] < 6) {
      t++;
    }
    while (t < b && rows[b] < 6) {
      b--;
    }
    if (r - l < 16 || b - t < 16) {
      return null;
    }
    return ImageTensor.scale(small.getSubimage(l, t, r - l + 1, b - t + 1), SAMPLE, SAMPLE)
        .getRGB(0, 0, SAMPLE, SAMPLE, null, 0, SAMPLE);
  }

  // При повёрнутом корпусе молния может отклоняться от вертикали.
  // Проверяем непрерывность линии на уровне груди и пояса.
  /** Ищет непрерывную контрастную линию молнии на груди и поясе. */
  static boolean hasZip(int[] pixels) {
    boolean[] ridges = new boolean[pixels.length];
    for (int y = 78; y < 285; y++) {
      for (int x = 53; x < 267; x++) {
        int i = y * SAMPLE + x;
        if (ImageTensor.paper(pixels[i])
            || ImageTensor.paper(pixels[i - RIDGE_OFFSET])
            || ImageTensor.paper(pixels[i + RIDGE_OFFSET])) {
          continue;
        }
        int a = lum(pixels[i - RIDGE_OFFSET]),
            b = lum(pixels[i + RIDGE_OFFSET]),
            c = lum(pixels[i]);
        int contrast = Math.max(21, (a + b) / 8);
        ridges[i] = Math.min(a, b) - c > contrast || c - Math.max(a, b) > contrast + 16;
      }
    }
    for (int cx = 80; cx <= 240; cx += 2) {
      for (int tilt = -32; tilt <= 32; tilt += 4) {
        int chest = 0, waist = 0;
        for (int y = 78; y < 285; y++) {
          int center = cx + (y - 180) * tilt / 200;
          for (int x = center - 5; x <= center + 5; x++) {
            if (ridges[y * SAMPLE + x]) {
              if (y < 180) {
                chest++;
              } else {
                waist++;
              }
              break;
            }
          }
        }
        if (chest >= MIN_RIDGE && waist >= MIN_RIDGE && chest + waist >= MIN_ZIP) {
          return true;
        }
      }
    }
    return false;
  }

  /** Образец цвета и фактуры исходной ткани. */
  private record Fabric(int[] rgb, int[] grain, int accent) {}

  /** Оценивает основной цвет, контраст и мелкую фактуру ткани. */
  private static Fabric fabric(int[] pixels) {
    int[][] hist = new int[3][256];
    int count = 0;
    for (int y = 76; y < 285; y++) {
      for (int x = 91; x < 229; x++) {
        int p = pixels[y * SAMPLE + x];
        if (ImageTensor.paper(p)) {
          continue;
        }
        for (int c = 0; c < 3; c++) {
          hist[c][p >> (16 - 8 * c) & 255]++;
        }
        count++;
      }
    }
    int[] base = new int[3];
    for (int c = 0; c < 3; c++) {
      int sum = 0;
      for (int value = 0; value < 256; value++) {
        sum += hist[c][value];
        if (sum > count / 2) {
          base[c] = value;
          break;
        }
      }
      if (count == 0) {
        base[c] = 180;
      }
    }
    int[] texture = new int[pixels.length];
    int n = 0, accent = 0, saturation = 0, accentCount = 0;
    int sampleLum = (77 * base[0] + 150 * base[1] + 29 * base[2]) >> 8;
    for (int y = 4; y < SAMPLE - 4; y++) {
      for (int x = 4; x < SAMPLE - 4; x++) {
        int i = y * SAMPLE + x;
        int p = pixels[i], l = lum(p);
        if (ImageTensor.paper(p)) {
          continue;
        }
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
        int sat = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
        if (x > 75 && x < 235 && y > 35 && y < 128 && sat > 60 && l > 115) {
          accentCount++;
          if (sat > saturation) {
            saturation = sat;
            accent = p & 0xffffff;
          }
        }
        if (Math.abs(l - sampleLum) > 42 || x < 85 || x > 235 || y < 58 || y > 280) {
          continue;
        }
        int mean =
            (lum(pixels[i - 3])
                    + lum(pixels[i + 3])
                    + lum(pixels[i - SAMPLE * 3])
                    + lum(pixels[i + SAMPLE * 3]))
                / 4;
        int detail = l - mean;
        if (Math.abs(detail) <= 26) {
          texture[n++] = Math.round(detail * .63f);
        }
      }
    }
    // Рассеиваем мелкие детали текстуры, чтобы на рукавах не повторялись
    // застёжка, контуры исходной позы и случайные объекты.
    int[] grain = new int[pixels.length];
    var random = new SplittableRandom(Arrays.hashCode(base));
    if (n > 200) {
      for (int i = 0; i < grain.length; i++) {
        grain[i] = texture[random.nextInt(n)];
      }
    }
    int chroma = Math.max(Math.abs(base[0] - base[1]), Math.abs(base[2] - base[1]));
    if (chroma > 30 || accentCount < 4 || accentCount > 550) {
      accent = 0;
    }
    return new Fabric(base, grain, accent);
  }
}
