package ru.lookbook.repository;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.MarketCache;

/** Общие результаты поиска и дневная квота обращений к источнику. */
@Repository
@RequiredArgsConstructor
public class MarketRepository {
  private final DatabaseClient db;

  public Mono<MarketCache> fresh(final String source, final String query) {
    return db.sql(
            "SELECT payload,checked_at FROM market_cache WHERE source=:s AND query=:q AND"
                + " expires_at>now()")
        .bind("s", source)
        .bind("q", query)
        .map(
            row ->
                new MarketCache(
                    row.get("payload", String.class), row.get("checked_at", Instant.class)))
        .one();
  }

  public Mono<MarketCache> save(
      final String source, final String query, final String payload, final long seconds) {
    return db.sql(
            """
            INSERT INTO market_cache(source,query,payload,expires_at)
            VALUES(:s,:q,:data,now()+:ttl * interval '1 second')
            ON CONFLICT(source,query) DO UPDATE SET payload=excluded.payload,
              expires_at=excluded.expires_at,checked_at=excluded.checked_at
            RETURNING checked_at
            """)
        .bind("s", source)
        .bind("q", query)
        .bind("data", payload)
        .bind("ttl", seconds)
        .map(row -> new MarketCache(payload, row.get("checked_at", Instant.class)))
        .one();
  }

  public Mono<Boolean> reserve(final String source, final int limit) {
    return db.sql(
            """
            INSERT INTO market_usage(source,day,requests) VALUES(:s,current_date,1)
            ON CONFLICT(source,day) DO UPDATE SET requests=market_usage.requests+1
            WHERE market_usage.requests<:quota RETURNING requests
            """)
        .bind("s", source)
        .bind("quota", limit)
        .map(r -> true)
        .one()
        .defaultIfEmpty(false);
  }

  public Mono<Void> cleanup() {
    return db.sql("DELETE FROM market_cache WHERE expires_at<=now()")
        .fetch()
        .rowsUpdated()
        .then(db.sql("DELETE FROM market_usage WHERE day<current_date").fetch().rowsUpdated())
        .then();
  }
}
