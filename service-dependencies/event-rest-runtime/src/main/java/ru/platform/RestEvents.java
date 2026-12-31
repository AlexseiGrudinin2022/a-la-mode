package ru.platform;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.reactive.TransactionalOperator;

/** Автоконфигурация event-rest-runtime. */
@AutoConfiguration
@EnableScheduling
@ConditionalOnClass(Peer.class)
@ConditionalOnProperty(name = "platform.event.enabled", matchIfMissing = true)
public class RestEvents {
  @Bean
  @ConditionalOnMissingBean
  Transport transport(final Peer peer) {
    return e -> peer.post(e.target(), "/internal/v1/events", e.ownerId(), e, Void.class);
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBean(EventHandler.class)
  EventInbox inbox(
      final Journal journal,
      final EventHandler handler,
      final TransactionalOperator tx,
      @Value("${spring.application.name}") final String app) {
    return new EventInbox(journal, handler, tx, app);
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnProperty(name = "events.publish", havingValue = "true")
  Dispatcher dispatcher(
      final Journal journal,
      final Transport transport,
      final MeterRegistry metrics,
      @Value("${platform.event.timeout:5s}") final java.time.Duration timeout,
      @Value("${platform.event.concurrency:4}") final int concurrency) {
    return new Dispatcher(journal, transport, metrics, timeout, concurrency);
  }
}
