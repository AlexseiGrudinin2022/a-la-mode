package ru.platform;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.web.server.WebFilter;

/** Автоконфигурация observability-starter. */
@AutoConfiguration
@ConditionalOnClass(WebFilter.class)
@ConditionalOnProperty(name = "platform.observability.enabled", matchIfMissing = true)
public class TraceConfiguration {
  @Bean
  @ConditionalOnMissingBean
  WebFilter requestTracing() {
    return (exchange, chain) -> {
      final String id = java.util.UUID.randomUUID().toString();
      exchange.getResponse().getHeaders().set("X-Request-ID", id);
      return chain.filter(exchange).contextWrite(c -> c.put("requestId", id));
    };
  }
}
