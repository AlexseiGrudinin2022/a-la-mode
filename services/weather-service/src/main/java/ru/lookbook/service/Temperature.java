package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import reactor.core.publisher.Mono;
import ru.lookbook.config.Limits;

/** Отсутствие значения в JSON нельзя интерпретировать как ноль градусов. */
@lombok.experimental.UtilityClass
class Temperature {
  Mono<Integer> read(final JsonNode value) {
    if (!value.isNumber()
        || !Double.isFinite(value.asDouble())
        || value.asDouble() < Limits.TEMP_MIN
        || value.asDouble() > Limits.TEMP_MAX) {
      return Mono.empty();
    }
    return Mono.just((int) Math.round(value.asDouble()));
  }
}
