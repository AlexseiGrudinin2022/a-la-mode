package ru.platform;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;

/** Автоконфигурация postgres-starter. */
@AutoConfiguration
@ConditionalOnClass(TransactionalOperator.class)
@ConditionalOnProperty(name = "platform.postgres.enabled", matchIfMissing = true)
public class DatabaseConfiguration {
  @Bean
  @ConditionalOnMissingBean
  TransactionalOperator transactions(final ReactiveTransactionManager manager) {
    return TransactionalOperator.create(manager);
  }
}
