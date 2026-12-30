package ru.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Аренда получается одним SQL-запросом. После исчерпания попыток нужен ручной повтор. */
@lombok.RequiredArgsConstructor
final class SqlJournal implements Journal {
  private final DatabaseClient db;
  private final ObjectMapper json;
  private final JournalSettings settings;

  @Override
  @lombok.SneakyThrows
  public Mono<Void> append(final Event e) {
    return db.sql("INSERT INTO outbox(id,target,aggregate,version,payload) VALUES(:i,:t,:a,:v,:p)")
        .bind("i", e.eventId())
        .bind("t", e.target())
        .bind("a", e.aggregateId())
        .bind("v", e.aggregateVersion())
        .bind("p", json.writeValueAsString(e))
        .fetch()
        .rowsUpdated()
        .then();
  }

  @lombok.SneakyThrows
  private Event decode(final String value) {
    return json.readValue(value, Event.class);
  }

  @Override
  public Flux<Lease> claim() {
    return db.sql(
            """
 UPDATE outbox SET due=now()+:lease * interval '1 millisecond',lease=gen_random_uuid()
 WHERE id IN (SELECT id FROM outbox o WHERE due<=now() AND NOT dead
   AND NOT EXISTS(SELECT 1 FROM outbox p WHERE (p.aggregate,p.target)=(o.aggregate,o.target)
   AND p.version<o.version)
   ORDER BY due LIMIT :batch FOR UPDATE SKIP LOCKED)
 RETURNING payload,lease
""")
        .bind("lease", settings.lease().toMillis())
        .bind("batch", settings.batchSize())
        .map(r -> new Lease(decode(r.get("payload", String.class)), r.get("lease", UUID.class)))
        .all();
  }

  @Override
  public Mono<Void> settle(final Lease l, final boolean success) {
    final var statement =
        success
            ? db.sql("DELETE FROM outbox WHERE id=:i AND lease=:l")
            : db.sql(
                    """
                    UPDATE outbox SET lease=NULL,attempts=attempts+1,dead=attempts+1>=:maximum,
                      due=now()+least(:backoff,power(2,attempts))*interval '1 second'
                    WHERE id=:i AND lease=:l
                    """)
                .bind("maximum", settings.maxAttempts())
                .bind("backoff", settings.maxBackoff().toSeconds());
    return statement
        .bind("i", l.event().eventId())
        .bind("l", l.token())
        .fetch()
        .rowsUpdated()
        .then();
  }

  @Override
  public Mono<Boolean> accept(final Event e) {
    return db.sql(
            "INSERT INTO inbox(source,id,aggregate,version) VALUES(:s,:i,:a,:v) ON CONFLICT DO"
                + " NOTHING")
        .bind("s", e.source())
        .bind("i", e.eventId())
        .bind("a", e.aggregateId())
        .bind("v", e.aggregateVersion())
        .fetch()
        .rowsUpdated()
        .map(n -> n == 1);
  }

  @Override
  public Mono<Void> retry(final UUID id) {
    return db.sql("UPDATE outbox SET attempts=0,dead=false,due=now() WHERE id=:i AND dead")
        .bind("i", id)
        .fetch()
        .rowsUpdated()
        .then();
  }

  @Override
  public Mono<Long> oldest() {
    return db.sql("SELECT coalesce(extract(epoch FROM now()-min(created)),0)::bigint FROM outbox")
        .map(r -> r.get(0, Long.class))
        .one();
  }
}
