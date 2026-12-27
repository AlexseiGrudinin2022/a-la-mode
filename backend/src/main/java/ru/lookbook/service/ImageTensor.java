package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.Map;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Подготавливает растровые изображения для вычислений ONNX Runtime. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ImageTensor {
  private static final int THREADS = 3;
  static final String MODELS = "models/";
  static final int CARD_SIDE = 800;
  private static final int PAPER_LEVEL = 244;

  /** Открывает сеанс с общим для всех моделей лимитом процессорных потоков. */
  static OrtSession openSession(String model) throws OrtException {
    try (var options = new OrtSession.SessionOptions()) {
      options.setIntraOpNumThreads(THREADS);
      return OrtEnvironment.getEnvironment().createSession(model, options);
    }
  }

  /** Проверяет, что все цветовые каналы входят в диапазон нейтрального фона. */
  static boolean paper(int rgb) {
    return (rgb >> 16 & 255) >= PAPER_LEVEL
        && (rgb >> 8 & 255) >= PAPER_LEVEL
        && (rgb & 255) >= PAPER_LEVEL;
  }

  /** Масштабирует изображение до входных размеров модели. */
  static BufferedImage scale(BufferedImage src, int width, int height) {
    return render(src, width, height, new Rectangle(0, 0, width, height), Color.WHITE);
  }

  /** Размещает кадр на квадратном холсте. Область отрисовки может выходить за его границы. */
  static BufferedImage canvas(BufferedImage src, int side, Rectangle area, Color background) {
    return render(src, side, side, area, background);
  }

  /** Приводит снимок к RGB, сохраняя белый цвет под прозрачными пикселями. */
  private static BufferedImage render(
      BufferedImage src, int width, int height, Rectangle area, Color background) {
    var target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = target.createGraphics();
    try {
      g.setColor(background);
      g.fillRect(0, 0, width, height);
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(src, area.x, area.y, area.width, area.height, Color.WHITE, null);
      return target;
    } finally {
      g.dispose();
    }
  }

  /** Нормализует каналы, выполняет модель и возвращает её первый результат. */
  static Object infer(OrtSession model, BufferedImage image, int size, float[] mean, float[] std)
      throws OrtException {
    var env = OrtEnvironment.getEnvironment();
    var small = scale(image, size, size);
    int n = size * size;
    var pixels = small.getRGB(0, 0, size, size, null, 0, size);
    var tensor = new float[3 * n];
    for (int c = 0; c < 3; c++) {
      for (int i = 0; i < n; i++) {
        float v = ((pixels[i] >> (16 - 8 * c)) & 255) / 255f;
        tensor[c * n + i] = (v - mean[c]) / std[c];
      }
    }
    try (var input =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(tensor), new long[] {1, 3, size, size});
        var result = model.run(Map.of(model.getInputNames().iterator().next(), input))) {
      return result.get(0).getValue();
    }
  }
}
