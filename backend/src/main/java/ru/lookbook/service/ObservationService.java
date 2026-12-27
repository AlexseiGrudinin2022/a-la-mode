package ru.lookbook.service;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.config.Limits;

/** Объединяет одновременные запросы погоды к одной точке и ограничивает нагрузку на Яндекс. */
@RequiredArgsConstructor
@Service
class ObservationService {
  static final String NORMAL = "NORMAL";
  private static final String API = "YANDEX_API", PAGE = "YANDEX_PAGE";
  static final int CAPACITY = 256;
  private static final int MAX_REQUESTS = 4, TIMEOUT_SECONDS = 7;
  private static final long RETRY_MS = TimeUnit.SECONDS.toMillis(30),
      TTL_MS = TimeUnit.HOURS.toMillis(1);

  private final YandexPageService page;
  private final YandexApiService api;
  private final Clock clock;
  private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
  private final Semaphore permits = new Semaphore(MAX_REQUESTS);

  /** Округлённые координаты для объединения погодных запросов. */
  private record Coordinates(double lat, double lon) {}

  /** Наблюдение с источником и временем получения. */
  record Sample(Integer temperature, String source, long at) {}

  private final SequencedMap<Coordinates, CompletableFuture<Sample>> cache = new LinkedHashMap<>();

  /** Завершает работу исполнителя виртуальных потоков. */
  @PreDestroy
  void close() {
    pool.shutdownNow();
  }

  /** Проверяет наличие ключа API. */
  boolean configured() {
    return api.configured();
  }

  /** Помечает отсутствие наблюдения для короткого повторного интервала. */
  private Sample unavailable() {
    return new Sample(null, NORMAL, clock.millis());
  }

  /** Выбирает источник по наличию ключа и проверяет полученную температуру. */
  private Sample read(Coordinates point) {
    if (!permits.tryAcquire()) {
      return unavailable();
    }
    try {
      int temperature =
          api.configured() ? api.read(point.lat, point.lon) : page.read(point.lat, point.lon);
      if (temperature < Limits.TEMP_MIN || temperature > Limits.TEMP_MAX) {
        return unavailable();
      }
      return new Sample(temperature, api.configured() ? API : PAGE, clock.millis());
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      return unavailable();
    } catch (Exception ex) {
      return unavailable();
    } finally {
      permits.release();
    }
  }

  /** Объединяет параллельные запросы и обновляет показания с началом нового местного часа. */
  private synchronized CompletableFuture<Sample> request(Coordinates point, ZoneId zone) {
    var instant = clock.instant();
    long now = instant.toEpochMilli();
    long hourStart = instant.atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli();
    cache
        .entrySet()
        .removeIf(
            entry -> {
              var sample = entry.getValue().getNow(null);
              return sample != null
                  && (now - sample.at >= (sample.temperature == null ? RETRY_MS : TTL_MS)
                      || entry.getKey().equals(point) && sample.at < hourStart);
            });
    if (cache.size() >= CAPACITY && !cache.containsKey(point)) {
      cache.pollFirstEntry();
    }
    return cache.computeIfAbsent(point, k -> CompletableFuture.supplyAsync(() -> read(k), pool));
  }

  /** Ожидает наблюдение в пределах тайм-аута и при сбое разрешает переход к норме. */
  Sample current(LocationService.Point p) {
    try {
      return request(
              new Coordinates(
                  LocationService.round(p.latitude()), LocationService.round(p.longitude())),
              p.zone())
          .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      return unavailable();
    } catch (ExecutionException | TimeoutException ex) {
      return unavailable();
    }
  }
}
