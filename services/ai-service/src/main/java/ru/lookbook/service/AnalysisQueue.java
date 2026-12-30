package ru.lookbook.service;

import ai.onnxruntime.OrtException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import ru.contract.ai.model.Analysis;
import ru.contract.ai.model.Command;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Mode;

/** Один вычислитель на процесс, ещё три кадра могут ждать своей очереди. */
@Service
public class AnalysisQueue {
  private final PhotoDecoder decoder;
  private final PhotoAnalysisService engine;
  private final ThreadPoolExecutor queue;
  private final Scheduler worker;
  private final Timer timer;

  public AnalysisQueue(PhotoDecoder decoder, PhotoAnalysisService engine, MeterRegistry registry) {
    this.decoder = decoder;
    this.engine = engine;
    queue = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(3));
    worker = Schedulers.fromExecutorService(queue);
    registry.gauge("analysis.pending", queue, q -> q.getQueue().size());
    registry.gauge("analysis.active", queue, ThreadPoolExecutor::getActiveCount);
    registry.gauge("analysis.sessions", ModelSessions.ACTIVE);
    timer = registry.timer("analysis.duration");
  }

  public Mono<Analysis> run(byte[] bytes, String mode) {
    return Mono.fromCallable(() -> timer.recordCallable(() -> compute(bytes, mode)))
        .subscribeOn(worker);
  }

  private Analysis compute(byte[] bytes, String mode) throws IOException, OrtException {
    var image = decoder.decode(bytes);
    var commands =
        engine.analyze(image, Mode.valueOf(mode)).stream()
            .map(r -> r.step())
            .map(
                s ->
                    new Command()
                        .action(s.action().name())
                        .kind(s.kind().name())
                        .color(s.color().name())
                        .region(s.region())
                        .matte(s.matte()))
            .toList();
    return new Analysis()
        .version(PhotoRecipe.VERSION)
        .modelSet("alamode-onnx-1")
        .width(image.getWidth())
        .height(image.getHeight())
        .steps(commands);
  }

  @jakarta.annotation.PreDestroy
  void close() {
    worker.dispose();
  }
}
