package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.Map;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Подготавливает растровые изображения для вычислений ONNX Runtime. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Inference {
  private static final int THREADS = 3;
  static final String MODELS = "models/";

  /** Открывает сеанс с общим для всех моделей лимитом процессорных потоков. */
  static OrtSession openSession(final String model) throws OrtException {
    try (var options = new OrtSession.SessionOptions()) {
      options.setIntraOpNumThreads(THREADS);
      return OrtEnvironment.getEnvironment().createSession(model, options);
    }
  }

  /** Нормализует каналы, выполняет модель и возвращает её первый результат. */
  static Object infer(
      final OrtSession model,
      final BufferedImage image,
      final int size,
      final float[] mean,
      final float[] std)
      throws OrtException {
    final var env = OrtEnvironment.getEnvironment();
    final var small = ImageTensor.scale(image, size, size);
    final int n = size * size;
    final var pixels = small.getRGB(0, 0, size, size, null, 0, size);
    final var tensor = new float[3 * n];
    for (int c = 0; c < 3; c++) {
      for (int i = 0; i < n; i++) {
        final float v = ((pixels[i] >> (16 - 8 * c)) & 255) / 255f;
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
