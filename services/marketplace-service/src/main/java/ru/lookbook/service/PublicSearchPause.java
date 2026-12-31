package ru.lookbook.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.CatalogPause;

/** После отказа публичного поиска сразу возвращает управление клиенту, без сна и повторов. */
@Component
@RequiredArgsConstructor
class PublicSearchPause {
  private final OzonProperties settings;
  private final Clock clock;
  private final AtomicReference<CatalogPause> restriction = new AtomicReference<>();

  Optional<CatalogPause> current() {
    return Optional.ofNullable(restriction.get()).filter(p -> p.retryAt() > clock.instant().toEpochMilli());
  }

  /** Общая для разных запросов пауза действует только на публичную выдачу. */
  <T> Mono<T> protect(final Mono<T> request) {
    return Mono.defer(() -> current().isPresent()
        ? Mono.error(new IllegalStateException("Публичный поиск приостановлен."))
        : request.doOnError(this::recordFailure));
  }

  private void recordFailure(final Throwable failure) {
    final Instant now = clock.instant();
    final Instant minimum = now.plus(settings.getRejectionPause());
    if (failure instanceof OzonPageParser.BlockedPage page) {
      postpone(minimum, page.verification);
    } else if (failure instanceof WebClientResponseException web) {
      final var status = web.getStatusCode();
      final var headers = web.getHeaders();
      if (status.equals(HttpStatus.FORBIDDEN) || status.equals(HttpStatus.TOO_MANY_REQUESTS)
          || status.equals(HttpStatus.SERVICE_UNAVAILABLE) && headers.containsHeader(HttpHeaders.RETRY_AFTER)) {
        final Instant retry = retryAfter(headers, now);
        final boolean verification = status.equals(HttpStatus.FORBIDDEN)
            && OzonPageParser.requiresVerification(web.getResponseBodyAsString(StandardCharsets.UTF_8));
        postpone(minimum.isAfter(retry) ? minimum : retry, verification);
      }
    }
  }

  private void postpone(final Instant until, final boolean verification) {
    final var next = new CatalogPause(verification, until.toEpochMilli());
    restriction.accumulateAndGet(next, (old, value) -> old != null && old.retryAt() > value.retryAt() ? old : value);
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
