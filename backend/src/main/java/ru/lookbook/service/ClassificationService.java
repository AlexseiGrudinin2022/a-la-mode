package ru.lookbook.service;

import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Kind;

/** Сопоставляет вектор изображения с признаками категорий одежды. */
@Service
class ClassificationService {
  private static final String LABELS = "labels.csv";
  private static final int EMBEDDING_SIZE = 512;

  private static final String CLIP_MODEL = ImageTensor.MODELS + "clip.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.48145466f, .4578275f, .40821073f};
  private static final float[] CHANNEL_STD = new float[] {.26862954f, .26130258f, .27577711f};

  private final OrtSession classifier;
  private final Map<float[], Kind> vectors = new LinkedHashMap<>();
  private final List<float[]> distractors = new ArrayList<>();
  private final List<float[]> croppedTops = new ArrayList<>();

  private final Map<String, float[]> scenes = new HashMap<>();

  ClassificationService() throws OrtException, IOException {
    try (var lines =
        new BufferedReader(
            new InputStreamReader(
                new ClassPathResource(LABELS).getInputStream(), StandardCharsets.UTF_8))) {
      for (String line; (line = lines.readLine()) != null; ) {
        var fields = line.split(",");
        var vector = new float[EMBEDDING_SIZE];
        for (int i = 0; i < vector.length; i++) {
          vector[i] = Float.parseFloat(fields[i + 1]);
        }
        if (fields[0].equals("WORN") || fields[0].equals("FLAT")) {
          scenes.put(fields[0], vector);
          continue;
        }
        if (fields[0].equals("TOP:cropped")) {
          croppedTops.add(vector);
          continue;
        }
        try {
          vectors.put(vector, Kind.valueOf(fields[0].split(":")[0]));
        } catch (IllegalArgumentException notGarment) {
          distractors.add(vector);
        }
      }
    }
    classifier = ImageTensor.openSession(CLIP_MODEL);
  }

  /** Освобождает сеанс модели при остановке приложения. */
  @PreDestroy
  void close() throws OrtException {
    classifier.close();
  }

  /** Оценивает преимущество сцены с человеком над предметной съёмкой. */
  double personScore(BufferedImage original) throws OrtException {
    var visual = embedding(original);
    return (dot(visual, scenes.get("WORN")) - dot(visual, scenes.get("FLAT")))
        / Math.sqrt(dot(visual, visual));
  }

  /** Получает вектор признаков снимка с нормализацией каналов модели. */
  private float[] embedding(BufferedImage image) throws OrtException {
    return ((float[][]) ImageTensor.infer(classifier, image, 224, CHANNEL_MEAN, CHANNEL_STD))[0];
  }

  /** Выбирает тип вещи с учётом способа выделения объекта. */
  Kind classify(BufferedImage image, boolean filterObjects) throws OrtException {
    var visual = embedding(image);
    var best =
        Collections.max(
            vectors.entrySet(), Comparator.comparingDouble(e -> dot(visual, e.getKey())));
    double length = Math.sqrt(dot(visual, visual));
    double score = dot(visual, best.getKey());
    double cropped = croppedTops.stream().mapToDouble(v -> dot(visual, v)).max().orElse(0);
    if (filterObjects
        && distractors.stream()
            .anyMatch(other -> dot(visual, other) > Math.max(score, cropped) + .012 * length)) {
      return null;
    }
    if (cropped > score && best.getValue() != Kind.TEE) {
      return Kind.TOP;
    }
    return best.getValue();
  }

  /** Вычисляет скалярное произведение векторов признаков. */
  private double dot(float[] a, float[] b) {
    double sum = 0;
    for (int i = 0; i < a.length; i++) {
      sum += a[i] * b[i];
    }
    return sum;
  }
}
