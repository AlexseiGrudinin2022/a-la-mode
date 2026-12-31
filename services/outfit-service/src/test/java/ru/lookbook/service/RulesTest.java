package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Season;

class RulesTest {
  @Test
  void prefersInsulationInFrostAndSkipsLightJackets() {
    final var service = new SeasonalStyleService();
    final var cold = service.conditions(Season.WINTER, -15, SeasonalStyleService.DEFAULTS);
    final var hot = service.conditions(Season.SUMMER, 30, SeasonalStyleService.DEFAULTS);
    final var a =
        new ru.lookbook.dto.Dto.Item(
            1L,
            "Бомбер",
            ru.lookbook.dto.Catalog.Kind.JACKET,
            null,
            null,
            false,
            false,
            null,
            null,
            null);
    final var b =
        new ru.lookbook.dto.Dto.Item(
            2L,
            "Утеплённый бомбер",
            ru.lookbook.dto.Catalog.Kind.JACKET,
            null,
            null,
            false,
            false,
            null,
            null,
            null);
    assertThat(service.suitable(a, cold)).isFalse();
    assertThat(service.suitable(b, cold)).isTrue();
    assertThat(service.suitable(b, hot)).isFalse();
    assertThat(service.score(b, cold)).isGreaterThan(service.score(a, cold));
  }

  @Test
  void adminThresholdsAndSeasonDefaultsAreUsed() {
    final var service = new SeasonalStyleService();
    final var rule =
        SettingsValidationService.weather(
            new ru.lookbook.dto.Dto.WeatherRules(
                "",
                Season.SUMMER,
                10,
                10,
                15,
                20,
                25,
                ru.lookbook.dto.Catalog.Air.COLD,
                ru.lookbook.dto.Catalog.Air.COOL,
                ru.lookbook.dto.Catalog.Air.HOT,
                ru.lookbook.dto.Catalog.Air.MILD));
    assertThat(service.conditions(null, null, rule).cold()).isTrue();
    assertThat(service.conditions(Season.SUMMER, 11, rule).cold()).isFalse();
    assertThat(service.conditions(Season.SUMMER, null, rule).air())
        .isEqualTo(ru.lookbook.dto.Catalog.Air.HOT);
    assertThat(service.conditions(Season.SUMMER, 0, rule).temperature()).isZero();
  }
}
