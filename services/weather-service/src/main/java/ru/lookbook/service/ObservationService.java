package ru.lookbook.service;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.config.Limits;
import ru.lookbook.config.WeatherSettings;

/** Один запрос на точку, обновление в начале местного часа и короткий кэш отказа. */
@Service
class ObservationService {
  static final String NORMAL = "NORMAL";
  private static final String API = "YANDEX_API", PAGE = "YANDEX_PAGE", BACKUP = "OPEN_METEO";
  private final YandexPageService page;
  private final YandexApiService api;
  private final OpenMeteoService backup;
  private final Clock clock;
  private final WeatherSettings settings;
  private final Semaphore permits;
  private final SequencedMap<Coordinates, Entry> cache = new LinkedHashMap<>();

  ObservationService(
      YandexPageService page,
      YandexApiService api,
      OpenMeteoService backup,
      Clock clock,
      WeatherSettings settings) {
    this.page = page;
    this.api = api;
    this.backup = backup;
    this.clock = clock;
    this.settings = settings;
    permits = new Semaphore(settings.getConcurrency());
  }

  /** Координаты после округления до сотых долей градуса. */
  private record Coordinates(double lat, double lon) {}

  /** Ответ поставщика с моментом получения или признак отсутствия данных. */
  record Sample(Integer temperature, String source, long at) {}

  /** До завершения цепочки все подписчики разделяют один запрос. */
  private static final class Entry {
    private final Mono<Sample> result;
    private volatile Sample sample;

    Entry(Mono<Sample> source) {
      result = source.doOnNext(value -> sample = value).cache();
    }
  }

  boolean configured() {
    return api.configured();
  }

  private Sample unavailable() {
    return new Sample(null, NORMAL, clock.millis());
  }

  private Mono<Sample> attempt(String source, Supplier<Mono<Integer>> request) {
    return Mono.defer(request)
        .timeout(settings.getRequestTimeout())
        .filter(t -> t >= Limits.TEMP_MIN && t <= Limits.TEMP_MAX)
        .map(t -> new Sample(t, source, clock.millis()))
        .onErrorResume(Exception.class, error -> Mono.empty());
  }

  private Mono<Sample> read(Coordinates p) {
    if (!permits.tryAcquire()) {
      return Mono.just(unavailable());
    }
    Mono<Sample> primary = configured() ? attempt(API, () -> api.read(p.lat, p.lon)) : Mono.empty();
    return primary
        .switchIfEmpty(attempt(PAGE, () -> page.read(p.lat, p.lon)))
        .switchIfEmpty(
            settings.isBackupEnabled()
                ? attempt(BACKUP, () -> backup.read(p.lat, p.lon))
                : Mono.empty())
        .switchIfEmpty(Mono.fromSupplier(this::unavailable))
        .doFinally(signal -> permits.release());
  }

  /** Под блокировкой только обновление карты, сетевые запросы выполняются после выхода. */
  private synchronized Mono<Sample> request(Coordinates point, ZoneId zone) {
    var now = clock.instant();
    var start = now.atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli();
    cache
        .entrySet()
        .removeIf(
            pair -> {
              var sample = pair.getValue().sample;
              if (sample == null) {
                return false;
              }
              var ttl = sample.temperature == null ? settings.getRetryDelay() : Duration.ofHours(1);
              return sample.at + ttl.toMillis() <= now.toEpochMilli()
                  || pair.getKey().equals(point) && sample.at < start;
            });
    if (cache.size() >= settings.getCacheEntries() && !cache.containsKey(point)) {
      cache.pollFirstEntry();
    }
    return cache.computeIfAbsent(point, k -> new Entry(Mono.defer(() -> read(k)))).result;
  }

  Mono<Sample> current(LocationService.Point p) {
    return Mono.defer(
        () ->
            request(
                new Coordinates(
                    LocationService.round(p.latitude()), LocationService.round(p.longitude())),
                p.zone()));
  }
}
