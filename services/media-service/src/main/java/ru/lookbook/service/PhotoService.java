package ru.lookbook.service;

import io.micrometer.core.instrument.MeterRegistry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.service.PhotoRenderingService.Result;

/**
 * Ищет сначала точный сценарий, затем однозначный силуэт. Анализ запускается только при промахе.
 */
@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class PhotoService {
  private final DraftService drafts;
  private final AnalysisPort analysis;
  private final PhotoRenderingService render;
  private final PhotoRecipeStore recipes;
  private final FlatTemplateService templates;
  private final PhotoDecoder decoder;
  private final MeterRegistry metrics;
  private static final int RENDER_THREADS = 2, CAPACITY = 8;
  private final Scheduler cpu = Schedulers.newBoundedElastic(RENDER_THREADS, CAPACITY, "render");
  private final java.util.concurrent.Semaphore slots = new java.util.concurrent.Semaphore(CAPACITY);

  @jakarta.annotation.PreDestroy
  void close() {
    cpu.dispose();
  }

  private record Frame(long owner, Mode mode, BufferedImage image, String fingerprint) {}

  public Mono<List<Dto.Preview>> process(final long owner, final byte[] file, final Mode mode) {
    return Mono.defer(
        () -> {
          if (!slots.tryAcquire()) {
            return Mono.error(new java.util.concurrent.RejectedExecutionException());
          }
          final long start = System.nanoTime();
          return Mono.fromCallable(
                  () -> {
                    final var image = decoder.decode(file);
                    return new Frame(owner, mode, image, recipes.fingerprint(image, mode));
                  })
              .subscribeOn(cpu)
              .flatMap(f -> resolve(f, file))
              .publishOn(cpu)
              .flatMap(
                  results ->
                      Mono.fromCallable(
                          () -> {
                            final List<Dto.Preview> previews = new java.util.ArrayList<>();
                            for (final var r : results) {
                              previews.add(store(owner, r));
                            }
                            return previews;
                          }))
              .doFinally(
                  signal -> {
                    slots.release();
                    metrics
                        .timer("photo.duration")
                        .record(
                            System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
                  });
        });
  }

  private Mono<List<Result>> resolve(final Frame f, final byte[] file) {
    return recipes
        .exact(f.owner, f.fingerprint)
        .flatMap(
            hit ->
                recipes.load(f.owner, hit, f.mode).publishOn(cpu).map(recipe -> execute(f, recipe)))
        .doOnNext(list -> metrics.counter("photo.path", "route", "exact").increment())
        .switchIfEmpty(Mono.defer(() -> similar(f)))
        .onErrorResume(
            e -> {
              log.warn("Сценарий недоступен, требуется анализ");
              return Mono.empty();
            })
        .switchIfEmpty(Mono.defer(() -> recognize(f, file)));
  }

  private Mono<List<Result>> similar(final Frame f) {
    if (f.mode != Mode.SPLIT) {
      return Mono.empty();
    }
    return Mono.fromCallable(() -> templates.measure(f.image))
        .subscribeOn(cpu)
        .flatMap(
            shape ->
                recipes
                    .templates(f.owner)
                    .publishOn(cpu)
                    .mapNotNull(list -> templates.match(shape, list))
                    .flatMap(
                        match ->
                            recipes
                                .load(f.owner, match, f.mode)
                                .publishOn(cpu)
                                .filter(
                                    r ->
                                        r.steps().size() == 1
                                            && match.getKind() == r.steps().getFirst().kind())
                                .map(
                                    r ->
                                        List.of(
                                            templates.apply(
                                                f.image, shape, r.steps().getFirst())))))
        .doOnNext(list -> metrics.counter("photo.path", "route", "shape").increment());
  }

  private Mono<List<Result>> recognize(final Frame f, final byte[] file) {
    metrics.counter("photo.path", "route", "analysis").increment();
    return analysis
        .analyze(file, f.mode, f.image.getWidth(), f.image.getHeight())
        .publishOn(cpu)
        .flatMap(
            steps -> {
              if (steps.isEmpty() && f.mode == Mode.SPLIT) {
                return Mono.just(List.<Result>of());
              }
              final var recipe = new PhotoRecipe(PhotoRecipe.VERSION, f.fingerprint, f.mode, steps);
              final var results = execute(f, recipe);
              final var signature =
                  f.mode == Mode.SPLIT
                      ? templates.signature(templates.measure(f.image), results)
                      : null;
              return recipes
                  .save(f.owner, recipe, signature)
                  .onErrorResume(
                      e -> {
                        log.warn("Не удалось сохранить сценарий");
                        return Mono.empty();
                      })
                  .thenReturn(results);
            });
  }

  private List<Result> execute(final Frame f, final PhotoRecipe recipe) {
    return recipe.steps().stream().map(s -> render.execute(f.image, s)).toList();
  }

  /** Кодирует результат и привязывает новый черновик к текущей сессии. */
  private Dto.Preview store(final long owner, final Result item) throws IOException {
    final var buffer = new ByteArrayOutputStream();
    if (!ImageIO.write(item.picture(), "jpg", buffer) || buffer.size() == 0) {
      throw new IOException("Не удалось закодировать черновик");
    }
    final var id = UUID.randomUUID();
    final var data = buffer.toByteArray();
    drafts.put(owner, id, data);
    return new Dto.Preview(
        id,
        Base64.getEncoder().encodeToString(data),
        item.step().kind(),
        item.step().color(),
        item.projection());
  }
}
