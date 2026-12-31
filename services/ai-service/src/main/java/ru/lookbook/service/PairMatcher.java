package ru.lookbook.service;

import lombok.experimental.UtilityClass;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.service.InstanceService.Region;

/** Объединяет части одной пары на предметном снимке до сохранения сценария. */
@UtilityClass
class PairMatcher {
  private static final double MIN_AREA_RATIO = .22;
  private static final double SHOE_DISTANCE = 1.55, JEWELRY_DISTANCE = 3.5;
  private static final double MAX_ROW_OFFSET = .75;
  private static final double MIN_OVERLAP_X = .25, MIN_OVERLAP_Y = .55;

  /** Для разных меток обуви требуем заметное перекрытие по обеим осям. */
  boolean matches(final Kind left, final Region a, final Kind right, final Region b) {
    final boolean jewelry = left == Kind.JEWELRY && right == Kind.JEWELRY;
    if (!jewelry && (left.group != Group.SHOES || right.group != Group.SHOES)) {
      return false;
    }
    final int first = a.pixels().cardinality();
    final int second = b.pixels().cardinality();
    if (Math.min(first, second) <= Math.max(first, second) * MIN_AREA_RATIO) {
      return false;
    }
    if (left != right) {
      // У частично закрытого ботинка модель часто видит только носок и выдаёт «туфли».
      return (left == Kind.SHOES || right == Kind.SHOES)
          && Math.min(a.right(), b.right()) - Math.max(a.left(), b.left()) + 1
              >= Math.min(a.width(), b.width()) * MIN_OVERLAP_X
          && Math.min(a.bottom(), b.bottom()) - Math.max(a.top(), b.top()) + 1
              >= Math.min(a.height(), b.height()) * MIN_OVERLAP_Y;
    }
    return Math.abs(a.centerY() - b.centerY()) < Math.max(a.height(), b.height()) * MAX_ROW_OFFSET
        && Math.abs(a.centerX() - b.centerX())
            < Math.max(a.width(), b.width()) * (jewelry ? JEWELRY_DISTANCE : SHOE_DISTANCE);
  }
}
