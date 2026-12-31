package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** Проверяет интервалы между попытками без реального ожидания и сети. */
class PublicSearchPauseTest {
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
  private final Clock clock = mock(Clock.class);
  private final PublicSearchPause pause = new PublicSearchPause(new OzonProperties(), clock);
  private final AtomicInteger calls = new AtomicInteger();
  private final Mono<Integer> request = pause.protect(Mono.fromSupplier(calls::incrementAndGet));

  @Test
  void distinguishesVerificationFromThrottlingAndExpiresTheNotice() {
    final byte[] body = "<title>Antibot Captcha</title>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    rejected(WebClientResponseException.create(403, "test", HttpHeaders.EMPTY, body, null));
    final var notice = pause.current().orElseThrow();
    assertThat(notice.verificationRequired()).isTrue();
    assertThat(notice.retryAt()).isEqualTo(START.plusSeconds(60).toEpochMilli());
    blockedAt(59);
    allowedAt(60);
    assertThat(pause.current()).isEmpty();
  }

  @Test
  void honorsRetryAfterSecondsAndDoesNotSubscribeWhilePaused() {
    rejected(webFailure(429, "120"));
    assertThat(pause.current().orElseThrow().verificationRequired()).isFalse();
    blockedAt(119);
    allowedAt(120);
  }

  @Test
  void honorsHttpDate() {
    rejected(webFailure(503, "Thu, 01 Jan 2026 00:01:30 GMT"));
    blockedAt(89);
    allowedAt(90);
  }

  @Test
  void invalidRetryAfterStillAppliesMinimum() {
    rejected(webFailure(403, "unknown"));
    blockedAt(59);
    allowedAt(60);
  }

  @Test
  void blockedHtmlAlsoPausesNewSearches() {
    rejected(new OzonPageParser.BlockedPage(true));
    blockedAt(1);
    allowedAt(60);
  }

  @Test
  void ordinaryMissingPageDoesNotBlockOtherSearches() {
    rejected(webFailure(404, "120"));
    allowedAt(0);
  }

  private void rejected(final RuntimeException failure) {
    when(clock.instant()).thenReturn(START);
    StepVerifier.create(pause.protect(Mono.error(failure))).expectErrorMatches(e -> e == failure).verify();
  }

  private void blockedAt(final int seconds) {
    when(clock.instant()).thenReturn(START.plusSeconds(seconds));
    StepVerifier.create(request).expectError(IllegalStateException.class).verify();
    assertThat(calls.get()).isZero();
  }

  private void allowedAt(final int seconds) {
    when(clock.instant()).thenReturn(START.plusSeconds(seconds));
    StepVerifier.create(request).expectNext(1).verifyComplete();
  }

  private static RuntimeException webFailure(final int status, final String retryAfter) {
    final var headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, retryAfter);
    return WebClientResponseException.create(status, "test", headers, new byte[0], null);
  }
}
