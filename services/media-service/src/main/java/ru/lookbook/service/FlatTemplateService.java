package ru.lookbook.service;

import static ru.lookbook.service.InstanceService.SIZE;

import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Step;
import ru.lookbook.entity.RecipeIndex;
import ru.lookbook.service.PhotoRenderingService.Result;

/** Проверяет применимость шаблона к одной вещи на однородном контрастном фоне. */
@Service
@RequiredArgsConstructor
class FlatTemplateService {
  private static final int GRID = 48, MIN_MARGIN = 4;
  private static final double MIN_AREA = .08, MAX_NOISE = .004, MAX_FILL = .94;
  private static final double REQUIRED_AGREEMENT = .98;
  private static final Set<Group> GROUPS =
      Set.of(Group.UPPER, Group.OUTER, Group.LOWER, Group.DRESS);
  private final PhotoRenderingService render;

  /** Маска нового снимка и её компактное представление с сохранением пропорций. */
  record Shape(BitSet pixels, BitSet signature) {}

  /** Отбрасывает шум, обрезанные предметы, неоднозначные фоны и кадры с несколькими вещами. */
  Shape measure(BufferedImage input) {
    var area = InstanceService.layout(input);
    int w = area.w(), h = area.h();
    var rgb = InstanceService.pixels(input, area);
    var mask = InstanceService.flatForeground(rgb, area.x(), area.y(), w, h);
    if (mask == null || mask.cardinality() < w * h * MIN_AREA) {
      return null;
    }
    int total = mask.cardinality();
    var regions = InstanceService.components(mask, Math.max(1, w * h / 4096));
    if (regions.size() != 1) {
      return null;
    }
    var pixels = regions.getFirst();
    var r = InstanceService.region(pixels);
    if (total - pixels.cardinality() > total * MAX_NOISE
        || r.left() - area.x() < MIN_MARGIN
        || r.top() - area.y() < MIN_MARGIN
        || area.x() + w - r.right() <= MIN_MARGIN
        || area.y() + h - r.bottom() <= MIN_MARGIN
        || pixels.cardinality() > r.width() * r.height() * MAX_FILL) {
      return null;
    }
    int side = Math.max(r.width(), r.height());
    var sample = new BitSet(GRID * GRID);
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        int i = r.left() + (r.width() - side) / 2 + (2 * x + 1) * side / (2 * GRID);
        int j = r.top() + (r.height() - side) / 2 + (2 * y + 1) * side / (2 * GRID);
        if (i >= 0 && i < SIZE && j >= 0 && j < SIZE && pixels.get(j * SIZE + i)) {
          sample.set(y * GRID + x);
        }
      }
    }
    return new Shape(pixels, sample);
  }

  /** Сверяет контур с результатом распознавания перед разрешением переноса на другие снимки. */
  String signature(Shape shape, List<Result> items) {
    if (shape == null || items.size() != 1) {
      return null;
    }
    var step = items.getFirst().step();
    if (step.action() != Action.ISOLATE
        || !GROUPS.contains(step.kind().group)
        || !agrees(shape.pixels, BitSet.valueOf(step.region()))) {
      return null;
    }
    return Base64.getEncoder().encodeToString(shape.signature.toByteArray());
  }

  /** Не подставляет тип, если схожие контуры были распознаны по-разному. */
  RecipeIndex match(Shape shape, List<RecipeIndex> templates) {
    RecipeIndex selected = null;
    for (var entry : templates) {
      var known = BitSet.valueOf(Base64.getDecoder().decode(entry.getSilhouette()));
      if (agrees(known, shape.signature)) {
        if (selected != null && selected.getKind() != entry.getKind()) {
          return null;
        }
        selected = entry;
      }
    }
    return selected;
  }

  /** Повторяет операцию выделения, пересчитывая форму, рисунок и цвет на новом снимке. */
  Result apply(BufferedImage input, Shape shape, Step step) {
    if (step.action() != Action.ISOLATE || !GROUPS.contains(step.kind().group)) {
      throw new IllegalArgumentException("Для этого предмета нужен новый анализ");
    }
    var isolated = InstanceService.layout(input).isolate(input, shape.pixels);
    var cutout = render.onWhite(isolated, render.foregroundColor(isolated));
    return cutout.result(step.kind(), shape.pixels);
  }

  /** Требует совпадения площади пересечения и объединения с небольшим допуском. */
  private boolean agrees(BitSet first, BitSet second) {
    var common = (BitSet) first.clone();
    common.and(second);
    int count = common.cardinality();
    return count > 0
        && count >= (first.cardinality() + second.cardinality() - count) * REQUIRED_AGREEMENT;
  }
}
