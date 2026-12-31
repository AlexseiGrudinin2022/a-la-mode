package ru.lookbook.service;

import java.time.Instant;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.repository.MarketRepository;
import ru.lookbook.repository.MarketUsageRepository;

/** Удаляет просроченные снимки и квоты прошлых дней вне обработки поиска. */
@Service
@RequiredArgsConstructor
class MarketCleanupService {
  private final MarketRepository cache;
  private final MarketUsageRepository usage;

  /** Планировщик повторно подписывается на один поток, поэтому время вычисляется при каждой подписке. */
  @Scheduled(fixedDelayString = "${market.cleanup.delay:1h}")
  Mono<Void> cleanup() {
    return Mono.defer(() -> {
      final Instant now = Instant.now();
      return cache.deleteByExpiresAtLessThanEqual(now)
          .then(usage.deleteByIdDayBefore(now.atOffset(ZoneOffset.UTC).toLocalDate()));
    });
  }
}
