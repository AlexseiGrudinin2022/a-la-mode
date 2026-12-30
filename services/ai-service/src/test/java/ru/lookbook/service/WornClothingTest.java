package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.BitSet;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Kind;

class WornClothingTest {
  @Test
  void disconnectedSleevesSurviveButIsolatedNoiseDoesNot() {
    final var mask = new BitSet();
    for (int y = 110; y < 240; y++) {
      mask.set(y * 512 + 150, y * 512 + 350);
      if (y < 168) {
        mask.set(y * 512 + 90, y * 512 + 140);
      }
    }
    mask.clear(140 * 512 + 200);
    mask.set(21 * 512 + 32);
    final var clean = WornClothingService.clean(mask);
    assertThat(clean.cardinality()).isEqualTo(130 * 200 + 58 * 50);
    assertThat(clean.get(135 * 512 + 100)).isTrue();
    assertThat(clean.get(21 * 512 + 32)).isFalse();
  }

  @Test
  void foreignProposalsDoNotTurnIntoAccessories() {
    assertThat(WornClothingService.Part.SHOES.resolve(Kind.TEE)).isNull();
    assertThat(WornClothingService.Part.BAG.resolve(Kind.KNIT)).isNull();
    assertThat(WornClothingService.Part.TOP.resolve(null)).isNull();
    assertThat(WornClothingService.Part.TOP.resolve(Kind.SHIRT)).isEqualTo(Kind.SHIRT);
  }
}
