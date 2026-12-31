package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Season;

class WeatherTest {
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
    final var normals = new ClimateNormalService();
    assertThat(normals.estimate(55.75, 37.62, LocalDate.of(2026, 1, 15))).isBetween(-12, -4);
    assertThat(normals.estimate(55.75, 37.62, LocalDate.of(2026, 7, 15))).isBetween(15, 23);
  }

  @Test
  void swapsSeasonsAtTheEquator() {
    final var north = new Season[] {Season.WINTER, Season.SPRING, Season.SUMMER, Season.AUTUMN};
    for (int i = 0; i < 12; i++) {
      final var date = LocalDate.of(2026, 12, 1).plusMonths(i);
      assertThat(Seasons.season(date, false)).isEqualTo(north[i / 3]);
      assertThat(Seasons.season(date, true)).isEqualTo(north[(i / 3 + 2) % 4]);
    }
  }
}
