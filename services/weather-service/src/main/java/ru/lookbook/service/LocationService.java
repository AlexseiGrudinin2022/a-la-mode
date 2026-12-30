package ru.lookbook.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;

/** Определяет место и часовой пояс по координатам или локальному справочнику городов. */
@Service
class LocationService {
  private static final String CITIES_RESOURCE = "climate/cities.tsv.gz";

  private static final double PRECISION = 100.0;

  /** Округляет координату до сотых долей градуса для погодного запроса. */
  static double round(final double coordinate) {
    return Math.round(coordinate * PRECISION) / PRECISION;
  }

  /** Координаты места с названием и часовым поясом. */
  record Point(double latitude, double longitude, String label, ZoneId zone) {}

  private final Map<String, Point> cities = new HashMap<>();

  LocationService() throws IOException {
    try (var in =
        new BufferedReader(
            new InputStreamReader(
                new GZIPInputStream(new ClassPathResource(CITIES_RESOURCE).getInputStream()),
                StandardCharsets.UTF_8))) {
      for (String line; (line = in.readLine()) != null; ) {
        final String[] parts = line.split("\\t");
        final String[] names = parts[0].split("\\|");
        ZoneId zone;
        try {
          zone = ZoneId.of(parts[3]);
        } catch (final DateTimeException e) {
          zone = ZoneOffset.UTC;
        }
        final double lat = Double.parseDouble(parts[1]), lon = Double.parseDouble(parts[2]);
        for (final String name : names) {
          if (name.isBlank()) {
            continue;
          }
          final String label = name;
          cities.putIfAbsent(key(name), new Point(lat, lon, label + ", " + parts[4], zone));
        }
      }
    }
  }

  /** Приводит название города к ключу справочника. */
  private String key(final String s) {
    return s.strip().toLowerCase(Locale.ROOT).replace('ё', 'е');
  }

  /** Находит координаты и часовой пояс города. */
  Point city(final String name) {
    final var p = cities.get(key(name));
    if (p == null) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND,
          "Город не найден. Укажите ближайший крупный город или выберите геопозицию.");
    }
    return p;
  }

  /** Разрешает входные данные браузера в точку наблюдения. */
  Point locate(final Dto.City request) {
    if (request.latitude() == null
        && request.longitude() == null
        && request.city() != null
        && request.city().strip().length() > 1) {
      return city(request.city());
    }
    if (request.latitude() == null
        || request.longitude() == null
        || !Double.isFinite(request.latitude())
        || !Double.isFinite(request.longitude())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Укажите город или разрешите определение геопозиции.");
    }
    final ZoneId zone =
        request.offset() == null
            ? ZoneOffset.UTC
            : ZoneOffset.ofTotalSeconds(
                Math.toIntExact(Duration.ofMinutes(request.offset()).toSeconds()));
    return new Point(round(request.latitude()), round(request.longitude()), "Моя геопозиция", zone);
  }
}
