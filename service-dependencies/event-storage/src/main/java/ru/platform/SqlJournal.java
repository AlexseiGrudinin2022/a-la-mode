package ru.platform;

import static org.springframework.data.relational.core.query.Criteria.where;
import static org.springframework.data.relational.core.query.Query.query;

import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.r2dbc.core.R2dbcEntityOperations;
import org.springframework.data.relational.core.mapping.Table;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

/** Журнал доставки. Отправка начинается только после получения всей порции из PostgreSQL. */
@RequiredArgsConstructor
final class SqlJournal implements Journal {
  private final R2dbcEntityOperations db;
  private final ObjectMapper json;
  private final JournalSettings settings;

  @Table("outbox")
  private record Outgoing(@Id UUID id, String target, long aggregate, long version, String payload) {}

  private record Entry(long age, Lease lease) {}

  @Override
  public Mono<Void> append(final Event e) {
    return db.insert(
            new Outgoing(
                e.eventId(), e.target(), e.aggregateId(), e.aggregateVersion(), json.writeValueAsString(e)))
        .then();
  }

  /** SKIP LOCKED разделяет аренды между исполнителями. Метрика читается без второго обращения к БД. */
  @Override
  public Mono<Batch> claim() {
    return db.getDatabaseClient()
        .sql(
            """
            WITH leased AS (
              UPDATE outbox SET due=now()+:lease * interval '1 millisecond', lease=gen_random_uuid()
              WHERE id IN (
                SELECT o.id FROM outbox o WHERE o.due<=now() AND NOT o.dead
                  AND NOT EXISTS (
                    SELECT 1 FROM outbox p WHERE (p.aggregate,p.target)=(o.aggregate,o.target)
                      AND p.version<o.version)
                ORDER BY o.due LIMIT :batch FOR UPDATE SKIP LOCKED)
              RETURNING payload, lease
            )
            SELECT age.seconds, leased.payload, leased.lease
            FROM (SELECT coalesce(extract(epoch FROM now()-min(created)),0)::bigint AS seconds FROM outbox) age
            LEFT JOIN leased ON true
            """)
        .bind("lease", settings.lease().toMillis())
        .bind("batch", settings.batchSize())
        .map(
            row -> {
              final var token = row.get("lease", UUID.class);
              final var lease =
                  token == null
                      ? null
                      : new Lease(json.readValue(row.get("payload", String.class), Event.class), token);
              return new Entry(row.get("seconds", Long.class), lease);
            })
        .all()
        .collectList()
        .map(rows -> new Batch(
            rows.getFirst().age(),
            rows.stream().map(Entry::lease).filter(Objects::nonNull).toList()));
  }

  /** Проверка аренды, счётчик попыток и отсрочка обновляются атомарно. */
  @Override
  public Mono<Void> settle(final Lease lease, final boolean success) {
    if (success) {
      final var owned = where("id").is(lease.event().eventId()).and("lease").is(lease.token());
      return db.delete(query(owned), Outgoing.class).then();
    }
    return db.getDatabaseClient()
        .sql(
            """
            UPDATE outbox SET lease=NULL,attempts=attempts+1,dead=attempts+1>=:maximum,
              due=now()+least(:backoff,power(2,attempts))*interval '1 second'
            WHERE id=:i AND lease=:l
            """)
        .bind("maximum", settings.maxAttempts())
        .bind("backoff", settings.maxBackoff().toSeconds())
        .bind("i", lease.event().eventId())
        .bind("l", lease.token())
        .fetch()
        .rowsUpdated()
        .then();
  }

  /** Дедупликация по двум уникальным ключам без окна между проверкой и вставкой. */
  @Override
  public Mono<Boolean> accept(final Event e) {
    return db.getDatabaseClient()
        .sql(
            """
            INSERT INTO inbox(source,id,aggregate,version) VALUES(:s,:i,:a,:v)
            ON CONFLICT DO NOTHING
            """)
        .bind("s", e.source())
        .bind("i", e.eventId())
        .bind("a", e.aggregateId())
        .bind("v", e.aggregateVersion())
        .fetch()
        .rowsUpdated()
        .map(n -> n == 1);
  }
}
