package ru.lookbook.service;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

/** После отказа публичного поиска сразу возвращает управление клиенту, без сна и повторов. */
@Component
@RequiredArgsConstructor
class PublicSearchPause {
  private final OzonProperties settings;
  private final Clock clock;
  private final AtomicReference<Instant> resumeAt = new AtomicReference<>(Instant.MIN);

  /** Общая для разных запросов пауза действует только на публичную выдачу. */
  <T> Mono<T> protect(final Mono<T> request) {
    return Mono.defer(() -> clock.instant().isBefore(resumeAt.get())
        ? Mono.error(new IllegalStateException("Публичный поиск приостановлен."))
        : request.doOnError(this::recordFailure));
  }

  private void recordFailure(final Throwable failure) {
    final Instant now = clock.instant();
    final Instant minimum = now.plus(settings.getRejectionPause());
    if (failure instanceof OzonPageParser.BlockedPage) {
      postpone(minimum);
    } else if (failure instanceof WebClientResponseException web) {
      final var status = web.getStatusCode();
      final var headers = web.getHeaders();
      if (status.equals(HttpStatus.FORBIDDEN) || status.equals(HttpStatus.TOO_MANY_REQUESTS)
          || status.equals(HttpStatus.SERVICE_UNAVAILABLE) && headers.containsKey(HttpHeaders.RETRY_AFTER)) {
        postpone(minimum);
        postpone(retryAfter(headers, now));
      }
    }
  }

  private void postpone(final Instant until) {
    resumeAt.accumulateAndGet(until, (current, next) -> current.isAfter(next) ? current : next);
  }

  /** Retry-After допускает как число секунд, так и дату HTTP. */
  private static Instant retryAfter(final HttpHeaders headers, final Instant now) {
    final String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
    if (value == null) {
      return now;
    }
    try {
      if (value.matches("[0-9]+")) {
        return now.plusSeconds(Integer.parseInt(value));
      }
      return Instant.ofEpochMilli(headers.getFirstDate(HttpHeaders.RETRY_AFTER));
    } catch (final IllegalArgumentException invalid) {
      return now;
    }
  }
}
