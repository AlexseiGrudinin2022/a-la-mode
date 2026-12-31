package ru.lookbook.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/**
 * Вычисляет близость запроса к коротким текстам на русском. Отдельная очередь от обработки фото.
 */
@Service
public class TextSimilarityService {
  private static final int MAX_BATCH = 25;
  private static final int MAX_CHARS = 512;
  private final Scheduler worker = Schedulers.newBoundedElastic(1, 32, "rubert");
  private final WordPiece tokenizer;
  private OrtSession session;

  public TextSimilarityService() throws IOException {
    tokenizer = new WordPiece(Files.readAllLines(Path.of(Inference.MODELS, "rubert-vocab.txt")));
  }

  public Mono<List<Double>> compare(final List<String> texts) {
    if (texts == null
        || texts.size() < 2
        || texts.size() > MAX_BATCH
        || texts.stream().anyMatch(t -> t == null || t.isBlank() || t.length() > MAX_CHARS)) {
      return Mono.error(
          new org.springframework.web.server.ResponseStatusException(
              org.springframework.http.HttpStatus.BAD_REQUEST,
              "Проверьте размер запроса к модели."));
    }
    return Mono.fromCallable(() -> compute(texts)).subscribeOn(worker);
  }

  private List<Double> compute(final List<String> texts) throws OrtException {
    if (session == null) {
      session = Inference.openSession(Inference.MODELS + "rubert.onnx");
    }
    final var tokens = texts.stream().map(tokenizer::encode).toList();
    final int width = tokens.stream().mapToInt(List::size).max().orElseThrow();
    final long[][] ids = new long[tokens.size()][width];
    final long[][] mask = new long[tokens.size()][width];
    for (int i = 0; i < tokens.size(); i++) {
      final var row = tokens.get(i);
      for (int j = 0; j < row.size(); j++) {
        ids[i][j] = row.get(j);
        mask[i][j] = 1;
      }
    }
    final var env = OrtEnvironment.getEnvironment();
    try (var input = OnnxTensor.createTensor(env, ids);
        var attention = OnnxTensor.createTensor(env, mask);
        var types = OnnxTensor.createTensor(env, new long[tokens.size()][width]);
        var result =
            session.run(
                Map.of("input_ids", input, "attention_mask", attention, "token_type_ids", types))) {
      final var vectors = (float[][][]) result.get(0).getValue();
      return IntStream.range(1, vectors.length)
          .mapToObj(i -> cosine(vectors[0][0], vectors[i][0]))
          .toList();
    }
  }

  /** Вектор первого токена представляет всю фразу. */
  private static double cosine(final float[] a, final float[] b) {
    double ab = 0, aa = 0, bb = 0;
    for (int i = 0; i < a.length; i++) {
      ab += a[i] * b[i];
      aa += a[i] * a[i];
      bb += b[i] * b[i];
    }
    return aa == 0 || bb == 0 ? 0 : ab / Math.sqrt(aa * bb);
  }

  @PreDestroy
  void close() throws OrtException {
    worker.dispose();
    if (session != null) {
      session.close();
    }
  }
}
