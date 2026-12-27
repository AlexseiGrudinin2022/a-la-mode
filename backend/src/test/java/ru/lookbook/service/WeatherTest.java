package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Season;

class WeatherTest {
  @Test
  void prefersInsulationInFrostAndSkipsLightJackets() {
    var service = new SeasonalStyleService();
    var cold = service.conditions(Season.WINTER, -15, SeasonalStyleService.DEFAULTS);
    var hot = service.conditions(Season.SUMMER, 30, SeasonalStyleService.DEFAULTS);
    var a =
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
    var b =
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
    var service = new SeasonalStyleService();
    var rule =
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

  @Test
  void acceptsOnlyProductPagesOnOzon() {
    assertThat(SettingsValidationService.ozon("https://www.ozon.ru/product/shoes-123/")).isTrue();
    assertThat(SettingsValidationService.ozon("https://ozon.ru.example.com/product/item/"))
        .isFalse();
    assertThat(SettingsValidationService.ozon("https://www.ozon.ru/other")).isFalse();
    assertThat(SettingsValidationService.ozon("javascript:alert(1)")).isFalse();
  }

  @Test
  void parsesOnlyCurrentYandexTemperature() throws Exception {
    assertThat(
            YandexPageService.parse(
                org.jsoup.Jsoup.parse(
                    "<h3>+21°</h3><span class='AppFactTemperature_value__hash'>−<!-- -->2<!--"
                        + " -->°</span>")))
        .isEqualTo(-2);
    assertThat(
            YandexPageService.parse(
                org.jsoup.Jsoup.parse("<span class='AppFactTemperature_value__abc'>0°</span>")))
        .isZero();
    assertThatThrownBy(() -> YandexPageService.parse(org.jsoup.Jsoup.parse("<p>Сегодня +23°</p>")))
        .isInstanceOf(java.io.IOException.class);
  }

  @Test
  void averagesAcrossMonthsAndLeapDay() throws Exception {
    assertThat(ClimateNormalService.interpolate(LocalDate.of(2024, 2, 29), m -> m == 2 ? 0 : 29))
        .isEqualTo(14);
    var normals = new ClimateNormalService();
    assertThat(normals.estimate(55.75, 37.62, LocalDate.of(2026, 1, 15))).isBetween(-12, -4);
    assertThat(normals.estimate(55.75, 37.62, LocalDate.of(2026, 7, 15))).isBetween(15, 23);
  }

  @Test
  void swapsSeasonsAtTheEquator() {
    var north = new Season[] {Season.WINTER, Season.SPRING, Season.SUMMER, Season.AUTUMN};
    for (int i = 0; i < 12; i++) {
      var date = LocalDate.of(2026, 12, 1).plusMonths(i);
      assertThat(WeatherService.season(date, false)).isEqualTo(north[i / 3]);
      assertThat(WeatherService.season(date, true)).isEqualTo(north[(i / 3 + 2) % 4]);
    }
  }
}
