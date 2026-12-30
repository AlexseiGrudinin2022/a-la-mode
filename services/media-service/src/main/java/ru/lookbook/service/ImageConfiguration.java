package ru.lookbook.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Подключение алгоритмов без зависимостей от Spring в модуле image-core. */
@Configuration
class ImageConfiguration {
  @Bean
  PhotoDecoder decoder() {
    return new PhotoDecoder();
  }

  @Bean
  WornRenderer wornRenderer() {
    return new WornRenderer();
  }

  @Bean
  PhotoRenderingService rendering(final WornRenderer worn) {
    return new PhotoRenderingService(worn);
  }
}
