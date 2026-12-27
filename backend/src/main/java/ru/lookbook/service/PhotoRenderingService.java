package ru.lookbook.service;

import static ru.lookbook.dto.PhotoRecipe.MATTE_SIDE;
import static ru.lookbook.service.ImageTensor.CARD_SIDE;
import static ru.lookbook.service.ImageTensor.paper;
import static ru.lookbook.service.ImageTensor.scale;

import ai.onnxruntime.OrtException;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Step;

/** Выполняет разрешённые команды над текущим снимком, не загружая модели при повторе. */
@Service
@RequiredArgsConstructor
class PhotoRenderingService {
  private static final int CLASSIFIER_CANVAS = 300,
      MIN_CUTOUT = 350,
      OPAQUE = 220,
      SAMPLE_STRIDE = 5;
  private static final double CLASSIFIER_CONTENT = 266.0, PHOTO_FILL = .87;
  private static final float MASK_CONTRAST = .15f;

  private static final String U2NETP_MODEL = ImageTensor.MODELS + "u2netp.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.485f, .456f, .406f};
  private static final float[] CHANNEL_STD = new float[] {.229f, .224f, .225f};

  private static final int MIN_RETOUCH_SPAN = 8;
  private static final int EDGE_ALPHA = 102;
  private final WornClothingService worn;

  /** Вырезка до определения категории. */
  record Cutout(BufferedImage picture, Color color, byte[] matte) {
    Cutout(BufferedImage picture, Color color) {
      this(picture, color, null);
    }

    /** Запоминает только разметку и решения классификатора. */
    Result result(Kind kind, BitSet region) {
      var action = region == null ? Action.CUT : Action.ISOLATE;
      var bits = region == null ? null : region.toByteArray();
      return new Result(new Step(action, kind, color, bits, matte), picture, null);
    }
  }

  /** Сопоставляет команду с полученным изображением и координатами для кисти. */
  record Result(Step step, BufferedImage picture, Dto.Projection projection) {}

  /** Применяет точную разметку только к тому кадру, для которого она была рассчитана. */
  Result execute(BufferedImage input, Step step) {
    return switch (step.action()) {
      case WORN -> {
        var item = worn.render(input, BitSet.valueOf(step.region()));
        yield new Result(step, item.image(), item.projection());
      }
      case ISOLATE -> {
        var isolated = InstanceService.layout(input).isolate(input, BitSet.valueOf(step.region()));
        var item = step.matte() == null ? onWhite(isolated, step.color()) : apply(isolated, step.matte());
        yield new Result(step, item.picture, null);
      }
      case CUT -> new Result(step, apply(input, step.matte()).picture, null);
      case RETOUCH -> new Result(step, retouch(input).picture, null);
    };
  }

  /** Обрезает поля после работы ластиком. */
  Cutout retouch(BufferedImage image) {
    int l = image.getWidth(), t = image.getHeight(), r = 0, b = 0;
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        int rgb = image.getRGB(x, y);
        if (!paper(rgb)) {
          l = Math.min(l, x);
          r = Math.max(r, x);
          t = Math.min(t, y);
          b = Math.max(b, y);
        }
      }
    }
    if (r - l < MIN_RETOUCH_SPAN || b - t < MIN_RETOUCH_SPAN) {
      throw unclear();
    }
    return image.getWidth() == CARD_SIDE && image.getHeight() == CARD_SIDE
        ? new Cutout(scale(image, CARD_SIDE, CARD_SIDE), foregroundColor(image))
        : onWhite(image.getSubimage(l, t, r - l + 1, b - t + 1), foregroundColor(image));
  }

  /** Оценивает цвет по пикселям переднего плана. */
  Color foregroundColor(BufferedImage image) {
    var counts = new int[Color.values().length];
    for (int y = 0; y < image.getHeight(); y += 2) {
      for (int x = 0; x < image.getWidth(); x += 2) {
        int rgb = image.getRGB(x, y);
        if (!paper(rgb)) {
          counts[nearest(rgb).ordinal()]++;
        }
      }
    }
    return Collections.max(
        Arrays.asList(Color.values()), Comparator.comparingInt(c -> counts[c.ordinal()]));
  }

  /** Вписывает предмет в квадрат с полями для классификатора. */
  BufferedImage paddedForClassification(BufferedImage image) {
    double ratio = CLASSIFIER_CONTENT / Math.max(image.getWidth(), image.getHeight());
    int w = Math.max(1, (int) (ratio * image.getWidth()));
    int h = Math.max(1, (int) (ratio * image.getHeight()));
    return centered(image, CLASSIFIER_CANVAS, w, h);
  }

  /** Помещает предмет на нейтральный фон без искажения пропорций. */
  Cutout onWhite(BufferedImage input, Color color) {
    double ratio = CARD_SIDE * PHOTO_FILL / Math.max(input.getWidth(), input.getHeight());
    int w = Math.max(1, (int) Math.round(input.getWidth() * ratio));
    int h = Math.max(1, (int) Math.round(input.getHeight() * ratio));
    return new Cutout(centered(input, CARD_SIDE, w, h), color);
  }

  /** Центрирует предмет на белом холсте с полями для нужной модели или карточки. */
  private static BufferedImage centered(BufferedImage image, int side, int w, int h) {
    return ImageTensor.canvas(
        image, side, new Rectangle((side - w) / 2, (side - h) / 2, w, h), java.awt.Color.WHITE);
  }

  /** Строит маску, удаляет фон и оценивает основной цвет. */
  Cutout cut(ModelSessions models, BufferedImage input) throws OrtException {
    float[][] mask =
        ((float[][][][]) ImageTensor.infer(
            models.get(U2NETP_MODEL), input, MATTE_SIDE, CHANNEL_MEAN, CHANNEL_STD))[0][0];
    float min = 1, max = 0;
    for (float[] row : mask) {
      for (float alpha : row) {
        min = Math.min(min, alpha);
        max = Math.max(max, alpha);
      }
    }
    if (max - min < MASK_CONTRAST) {
      throw unclear();
    }
    var values = new byte[MATTE_SIDE * MATTE_SIDE];
    for (int y = 0; y < MATTE_SIDE; y++) {
      for (int x = 0; x < MATTE_SIDE; x++) {
        float a = Math.clamp(((mask[y][x] - min) / (max - min) - .12f) / .76f, 0f, 1f);
        values[y * MATTE_SIDE + x] = (byte) Math.round(a * 255);
      }
    }
    return apply(input, values);
  }

  /** Строит изображение по маске U²-NetP с исходного или повторного прохода. */
  private Cutout apply(BufferedImage input, byte[] values) {
    var matte = new BufferedImage(MATTE_SIDE, MATTE_SIDE, BufferedImage.TYPE_INT_RGB);
    int x0 = MATTE_SIDE, y0 = MATTE_SIDE, x1 = 0, y1 = 0, count = 0;
    for (int y = 0; y < MATTE_SIDE; y++) {
      for (int x = 0; x < MATTE_SIDE; x++) {
        int value = values[y * MATTE_SIDE + x] & 255;
        matte.setRGB(x, y, value * 0x010101);
        if (value > EDGE_ALPHA) {
          x0 = Math.min(x, x0);
          y0 = Math.min(y, y0);
          x1 = Math.max(x, x1);
          y1 = Math.max(y, y1);
          count++;
        }
      }
    }
    if (count < MIN_CUTOUT) {
      throw unclear();
    }
    int w = input.getWidth(), h = input.getHeight();
    var alpha = scale(matte, w, h);
    var pixels = scale(input, w, h);
    var votes = new int[Color.values().length];
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        int a = alpha.getRGB(x, y) & 255;
        int pixel = pixels.getRGB(x, y);
        if (a > OPAQUE && x % SAMPLE_STRIDE == 0 && y % SAMPLE_STRIDE == 0) {
          votes[nearest(pixel).ordinal()]++;
        }
        int rgb = 0;
        for (int shift = 0; shift < 24; shift += 8) {
          int channel = (pixel >> shift) & 255;
          rgb |= (255 - (255 - channel) * a / 255) << shift;
        }
        pixels.setRGB(x, y, rgb);
      }
    }
    Color color =
        Collections.max(
            Arrays.asList(Color.values()), Comparator.comparingInt(c -> votes[c.ordinal()]));
    int left = Math.max(0, x0 - 3) * w / MATTE_SIDE, top = Math.max(0, y0 - 3) * h / MATTE_SIDE;
    int cw = Math.min(MATTE_SIDE, x1 + 4) * w / MATTE_SIDE - left;
    int ch = Math.min(MATTE_SIDE, y1 + 4) * h / MATTE_SIDE - top;
    var cutout = onWhite(pixels.getSubimage(left, top, cw, ch), color);
    return new Cutout(cutout.picture, color, values);
  }

  /** Сопоставляет оттенок, насыщенность и яркость с цветами справочника. */
  private static Color nearest(int rgb) {
    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
    float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
    float h = hsb[0] * 360, s = hsb[1], v = hsb[2];
    if (v < .22 || (s < .16 && v < .32)) {
      return Color.BLACK;
    }
    if (s < .11) {
      return v > .81 ? Color.WHITE : Color.GREY;
    }
    if (h < 15 || h >= 335) {
      return v > .75 && s < .59 ? Color.PINK : Color.RED;
    }
    if (h < 50) {
      return v < .62 ? Color.BROWN : s < .49 ? Color.BEIGE : Color.ORANGE;
    }
    if (h < 75) {
      return v < .65 ? Color.KHAKI : Color.YELLOW;
    }
    if (h < 170) {
      return Color.GREEN;
    }
    if (h < 255) {
      return v > .78 && s < .53 ? Color.SKY : Color.BLUE;
    }
    return h < 310 ? Color.PURPLE : Color.PINK;
  }

  /** Возвращает понятное пользователю сообщение о неразличимом объекте. */
  private ResponseStatusException unclear() {
    return new ResponseStatusException(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "Не удалось выделить вещь. Снимите её целиком на контрастном однотонном фоне.");
  }
}
