package ru.lookbook.service;

import java.time.LocalDate;
import java.time.Month;
import ru.lookbook.dto.Catalog.Season;

/** Сезон и резервный город для подбора при недоступности погодного сервиса. */
@lombok.experimental.UtilityClass
class Seasons {
  private static final String DEFAULT_CITY = "Москва";
  private static final int HALF_YEAR = 6;

  /** Определяет сезон по дате сервера для северного полушария. */
  static Season currentSeason() {
    return season(LocalDate.now(), false);
  }

  /** Учитывает сдвиг сезонов между полушариями. */
  static Season season(final LocalDate date, final boolean south) {
    final Month month = date.getMonth().plus(south ? HALF_YEAR : 0);
    return switch (month) {
      case DECEMBER, JANUARY, FEBRUARY -> Season.WINTER;
      case MARCH, APRIL, MAY -> Season.SPRING;
      case JUNE, JULY, AUGUST -> Season.SUMMER;
      case SEPTEMBER, OCTOBER, NOVEMBER -> Season.AUTUMN;
    };
  }

  /** Выбирает резервный город для подбора без координат. */
  static String fallbackCity(final String city) {
    return city.isBlank() ? DEFAULT_CITY : city;
  }
}
