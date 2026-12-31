package ru.lookbook.service;

import static ru.lookbook.dto.PhotoRecipe.MATTE_SIDE;

import ai.onnxruntime.OrtException;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.dto.PhotoRecipe.Step;
import ru.lookbook.service.PhotoRenderingService.Cutout;
import ru.lookbook.service.PhotoRenderingService.Result;

/** Получает разметку и команды из ответов моделей при отсутствии подходящего сценария. */
@Service
@RequiredArgsConstructor
class PhotoAnalysisService {
  private static final double PERSON_MARGIN = -.008;
  private final ClassificationService classification;
  private final InstanceDetector instances;
  private final WornClothingService worn;
  private final WornRenderer renderer;
  private final PhotoRenderingService render;

  /** Сеансы живут только до завершения анализа одного кадра, включая обработку всех его вещей. */
  List<Result> analyze(final BufferedImage input, final Mode mode) throws OrtException {
    try (var models = new ModelSessions()) {
      return switch (mode) {
        case SPLIT -> split(models, input);
        case SINGLE -> {
          final var cutout = cut(models, input);
          yield List.of(
              cutout.result(classification.classify(models, cutout.picture(), false), null));
        }
        case RETOUCH -> {
          final var part = render.retouch(input);
          final var kind = classification.classify(models, part.picture(), false);
          final var command = new Step(Action.RETOUCH, kind, part.color(), null, null);
          yield List.of(new Result(command, part.picture(), null));
        }
      };
    }
  }

  /** Предмет до проверки на объединение в пару. */
  private record Candidate(InstanceService.Region region, Cutout image, Kind kind) {}

  /** Различает кадры с человеком и раскладку предметов. */
  private List<Result> split(final ModelSessions models, final BufferedImage original)
      throws OrtException {
    final var body = worn.locate(models, original);
    if (body.person() || classification.personScore(models, original) > PERSON_MARGIN) {
      // Если на фото человек, исключаем общий поиск предметов даже при пустой маске одежды.
      // Так в список вещей не попадут руки, лицо и мебель.
      return fromPerson(models, original, body);
    }
    final var frame = instances.detect(models, original);
    if (frame.regions().isEmpty()) {
      final Cutout single = cut(models, original);
      final var type = classification.classify(models, single.picture(), true);
      return type == null ? List.of() : List.of(single.result(type, null));
    }
    return previewPairs(original, frame, findCandidates(models, original, frame));
  }

  /** Сохраняет только очищенные контуры одежды, без разметки лица или тела. */
  private List<Result> fromPerson(
      final ModelSessions models, final BufferedImage original, final WornClothingService.Body body)
      throws OrtException {
    final var results = new ArrayList<Result>();
    for (final var piece : worn.extract(models, original, body)) {
      final var item = renderer.render(original, piece.mask());
      final var kind = piece.part().resolve(classification.classify(models, item.image(), true));
      if (kind != null) {
        final var color = render.foregroundColor(item.image());
        final var step = new Step(Action.WORN, kind, color, piece.mask().toByteArray(), null);
        results.add(new Result(step, item.image(), item.projection()));
      }
    }
    return results;
  }

  /** Ищет предметы в порядке областей исходного кадра и объединяет мелкие аксессуары. */
  private Deque<Candidate> findCandidates(
      final ModelSessions models, final BufferedImage original, final InstanceService.Frame frame)
      throws OrtException {
    final Deque<Candidate> found = new ArrayDeque<>();
    final Set<InstanceService.Region> processed = new HashSet<>();
    for (final var region : frame.regions()) {
      if (!processed.add(region)) {
        continue;
      }
      final var twin =
          frame.regions().stream()
              .filter(other -> !processed.contains(other) && smallPair(region, other, frame))
              .findFirst();
      if (twin.isPresent()) {
        final var pair = (BitSet) region.pixels().clone();
        pair.or(twin.get().pixels());
        final var combined = render.onWhite(frame.isolate(original, pair), Color.GREY);
        Kind kind = classification.classify(models, combined.picture(), false);
        if (kind == Kind.BELT && region.height() > region.width() * 1.5) {
          kind = Kind.JEWELRY;
        }
        if (kind == Kind.JEWELRY || kind == Kind.GLASSES) {
          processed.add(twin.get());
          found.add(new Candidate(InstanceService.region(pair), combined, kind));
          continue;
        }
      }
      final var candidate = recognize(models, region, frame.isolate(original, region.pixels()));
      if (candidate != null) {
        found.addLast(candidate);
      }
    }
    return found;
  }

  /** Повторяет классификацию по исходной маске, если вырезка потеряла важные детали. */
  private Candidate recognize(
      final ModelSessions models, final InstanceService.Region region, final BufferedImage isolated)
      throws OrtException {
    Cutout part;
    try {
      part = cut(models, isolated);
    } catch (final ru.lookbook.dto.ImageFailure ex) {
      if (ex.isMalformed()) {
        throw ex;
      }
      part = render.onWhite(isolated, render.foregroundColor(isolated));
    }
    var type = classification.classify(models, part.picture(), true);
    if (type == null) {
      // Повторное удаление фона может повредить тонкие бретели и светлые ткани.
      // В таком случае используем маску предмета с увеличенными полями.
      type = classification.classify(models, render.paddedForClassification(isolated), true);
      if (type != null) {
        part = render.onWhite(isolated, render.foregroundColor(isolated));
      }
    }
    return type == null ? null : new Candidate(region, part, type);
  }

  /** Объединяет совпадающие пары обуви и украшений до создания черновиков. */
  private List<Result> previewPairs(
      final BufferedImage original,
      final InstanceService.Frame frame,
      final Deque<Candidate> found) {
    final List<Result> results = new ArrayList<>();
    while (!found.isEmpty()) {
      final var first = found.removeFirst();
      final var pair = found.stream().filter(b -> pair(first, b)).findFirst();
      if (pair.isPresent()) {
        final var pixels = (BitSet) first.region.pixels().clone();
        pixels.or(pair.get().region.pixels());
        final var combined = frame.isolate(original, pixels);
        final var kind = first.kind == Kind.SHOES ? pair.get().kind : first.kind;
        results.add(render.onWhite(combined, first.image.color()).result(kind, pixels));
        found.remove(pair.get());
      } else {
        results.add(first.image.result(first.kind, first.region.pixels()));
      }
    }
    return results;
  }

  private boolean pair(final Candidate first, final Candidate second) {
    return first.image.color() == second.image.color()
        && PairMatcher.matches(first.kind, first.region, second.kind, second.region);
  }

  /** Распознаёт небольшую пару предметов по размерам и положению. */
  private boolean smallPair(
      final InstanceService.Region a,
      final InstanceService.Region b,
      final InstanceService.Frame frame) {
    return a.width() < frame.w() * .13
        && a.height() < frame.h() * .18
        && Math.abs(a.centerX() - b.centerX()) < a.width() * 4
        && Math.abs(a.centerY() - b.centerY()) < a.height() * .22
        && Math.abs(a.height() - b.height()) < a.height() * .25
        && Math.abs(a.width() - b.width()) < a.width() * .4;
  }

  private static final float MASK_CONTRAST = .15f;

  private static final String U2NETP_MODEL = Inference.MODELS + "u2netp.onnx";
  private static final float[] CHANNEL_MEAN = new float[] {.485f, .456f, .406f};
  private static final float[] CHANNEL_STD = new float[] {.229f, .224f, .225f};

  /** Строит маску, удаляет фон и оценивает основной цвет. */
  Cutout cut(final ModelSessions models, final BufferedImage input) throws OrtException {
    final float[][] mask =
        ((float[][][][])
                Inference.infer(
                    models.get(U2NETP_MODEL), input, MATTE_SIDE, CHANNEL_MEAN, CHANNEL_STD))
            [0][0];
    float min = 1, max = 0;
    for (final float[] row : mask) {
      for (final float alpha : row) {
        min = Math.min(min, alpha);
        max = Math.max(max, alpha);
      }
    }
    if (max - min < MASK_CONTRAST) {
      throw render.unclear();
    }
    final var values = new byte[MATTE_SIDE * MATTE_SIDE];
    for (int y = 0; y < MATTE_SIDE; y++) {
      for (int x = 0; x < MATTE_SIDE; x++) {
        final float a = Math.clamp(((mask[y][x] - min) / (max - min) - .12f) / .76f, 0f, 1f);
        values[y * MATTE_SIDE + x] = (byte) Math.round(a * 255);
      }
    }
    return render.apply(input, values);
  }
}
