package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.BitSet;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.service.InstanceService.Region;

/** Два перекрывающихся ботинка и разные вещи рядом на одном снимке. */
class PairMatcherTest {
  private Region shoe(final int x, final int y) {
    final var mask = new BitSet();
    mask.set(0, 100);
    return new Region(mask, x, y, x + 99, y + 109);
  }

  @Test
  void recognizesPartiallyHiddenBootInEitherOrder() {
    final var front = shoe(10, 20);
    final var back = shoe(55, 10);
    assertThat(PairMatcher.matches(Kind.BOOTS, front, Kind.SHOES, back)).isTrue();
    assertThat(PairMatcher.matches(Kind.SHOES, back, Kind.BOOTS, front)).isTrue();
  }

  @Test
  void keepsDistinctTypesAndRowsSeparate() {
    final var a = shoe(10, 10);
    assertThat(PairMatcher.matches(Kind.BOOTS, a, Kind.SHOES, shoe(120, 10))).isFalse();
    assertThat(PairMatcher.matches(Kind.BOOTS, a, Kind.SNEAKERS, shoe(40, 10))).isFalse();
    assertThat(PairMatcher.matches(Kind.BOOTS, a, Kind.SHOES, shoe(30, 95))).isFalse();
    assertThat(PairMatcher.matches(Kind.TEE, a, Kind.TEE, shoe(40, 10))).isFalse();
  }
}
