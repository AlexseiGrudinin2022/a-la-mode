package ru.lookbook.service;

import java.io.EOFException;
import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.ChronoUnit;
import java.util.function.IntUnaryOperator;
import java.util.zip.GZIPInputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/** Оценивает обычную температуру на дату по локальным данным WorldClim. */
@Service
class ClimateNormalService {
  private static final String GRID_RESOURCE = "climate/monthly.bin.gz";
  private static final int REFERENCE_DAY = 15;

  private static final int MONTHS = Month.values().length, CELLS_PER_DEGREE = 6;
  private static final int WIDTH = 2160, HEIGHT = 1080, ONE_MONTH = WIDTH * HEIGHT;
  private final byte[] grid;

  ClimateNormalService() throws IOException {
    try (var in = new GZIPInputStream(new ClassPathResource(GRID_RESOURCE).getInputStream())) {
      grid = in.readNBytes(MONTHS * ONE_MONTH);
      if (grid.length != MONTHS * ONE_MONTH) {
        throw new EOFException("Incomplete climate grid");
      }
    }
  }

  // В данных WorldClim нет значений над водой. У берега ищем ближайшую сушу.
  /** Находит ближайшую ячейку суши, переходя через границу долгот при необходимости. */
  private int index(final double lat, final double lon) {
    final int row = Math.clamp((int) ((90 - lat) * CELLS_PER_DEGREE), 0, HEIGHT - 1),
        col = Math.clamp((int) ((180 + lon) * CELLS_PER_DEGREE), 0, WIDTH - 1);
    for (int radius = 0; radius <= WIDTH / 2; radius++) {
      for (int y = Math.max(0, row - radius); y <= Math.min(HEIGHT - 1, row + radius); y++) {
        for (int x = col - radius; x <= col + radius; x++) {
          if (Math.abs(y - row) != radius && Math.abs(x - col) != radius) {
            x = col + radius - 1;
            continue;
          }
          final int id = y * WIDTH + Math.floorMod(x, WIDTH);
          if (grid[id] != Byte.MIN_VALUE) {
            return id;
          }
        }
      }
    }
    throw new IllegalStateException("Empty climate grid");
  }

  /**
   * Возвращает климатическую норму в целых градусах Цельсия.
   *
   * @param lat широта в градусах
   * @param lon долгота в градусах
   * @param day местная дата в точке наблюдения
   * @return температура по многолетним месячным значениям.
   */
  int estimate(final double lat, final double lon, final LocalDate day) {
    final int id = index(lat, lon);
    return interpolate(day, m -> grid[(m - 1) * ONE_MONTH + id]);
  }

  /** Интерполирует значения между серединами месяцев с учётом длины месяца. */
  static int interpolate(final LocalDate day, final IntUnaryOperator monthly) {
    var mid = day.withDayOfMonth(REFERENCE_DAY);
    if (day.isBefore(mid)) {
      mid = mid.minusMonths(1);
    }
    final var next = mid.plusMonths(1);
    final double portion =
        ChronoUnit.DAYS.between(mid, day) / (double) ChronoUnit.DAYS.between(mid, next);
    return (int)
        Math.round(
            monthly.applyAsInt(mid.getMonthValue()) * (1 - portion)
                + monthly.applyAsInt(next.getMonthValue()) * portion);
  }
}
