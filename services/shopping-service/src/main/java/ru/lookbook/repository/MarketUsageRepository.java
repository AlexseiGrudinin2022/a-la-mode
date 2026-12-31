package ru.lookbook.repository;

import java.time.LocalDate;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.MarketUsage;

/** Суточные лимиты запросов по магазинам. */
public interface MarketUsageRepository extends Repository<MarketUsage, MarketUsage.Key> {
  Mono<Void> deleteByIdDayBefore(LocalDate today);

  /** Проверка лимита и резервирование запроса атомарны для всех экземпляров сервиса. */
  @Modifying
  @Query("""
      INSERT INTO market_usage(source,day,requests) VALUES(:source,:day,1)
      ON CONFLICT(source,day) DO UPDATE SET requests=market_usage.requests+1
      WHERE market_usage.requests < :quota
      """)
  Mono<Boolean> reserve(String source, LocalDate day, int quota);
}
