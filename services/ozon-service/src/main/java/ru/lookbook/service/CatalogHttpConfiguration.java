package ru.lookbook.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/** Отдельный HTTP-клиент для внешних источников, без внутренних токенов приложения. */
@Configuration(proxyBeanMethods = false)
class CatalogHttpConfiguration {
  @Bean
  WebClient catalogClient() {
    return WebClient.builder()
        .codecs(c -> c.defaultCodecs().maxInMemorySize(OzonSourceClient.MAX_BYTES))
        .build();
  }
}
