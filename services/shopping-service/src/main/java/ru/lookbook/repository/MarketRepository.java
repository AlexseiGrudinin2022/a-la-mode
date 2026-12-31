package ru.lookbook.repository;

import java.time.Instant;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.MarketCache;

/** Снимки выдачи по магазину и поисковой фразе. */
public interface MarketRepository extends Repository<MarketCache, MarketCache.Key> {
  Mono<MarketCache.Entry> findByIdAndExpiresAtAfter(MarketCache.Key id, Instant now);

  Mono<Void> deleteByExpiresAtLessThanEqual(Instant now);

  /** Атомарно обновляет снимок и срок действия, даже если несколько экземпляров попали в один промах кеша. */
  @Modifying
  @Query("""
      INSERT INTO market_cache(source,query,payload,checked_at,expires_at)
      VALUES(:source,:query,:payload,:checkedAt,:expiresAt)
      ON CONFLICT(source,query) DO UPDATE SET payload=excluded.payload,
        expires_at=excluded.expires_at,checked_at=excluded.checked_at
      WHERE market_cache.checked_at <= excluded.checked_at
      """)
  Mono<Void> upsert(String source, String query, String payload, Instant checkedAt, Instant expiresAt);
}
