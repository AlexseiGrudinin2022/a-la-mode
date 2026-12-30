package ru.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.r2dbc.core.DatabaseClient;

/** Автоконфигурация event-storage. */
@AutoConfiguration
@EnableConfigurationProperties(JournalSettings.class)
@ConditionalOnClass(DatabaseClient.class)
@ConditionalOnProperty(name = "platform.event.enabled", matchIfMissing = true)
public class JournalConfiguration {
  @Bean
  @ConditionalOnMissingBean
  Journal journal(
      final DatabaseClient db, final ObjectMapper mapper, final JournalSettings settings) {
    return new SqlJournal(db, mapper, settings);
  }
}
