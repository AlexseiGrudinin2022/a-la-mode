package ru.platform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Преобразует типизированные снимки состояния для хранения и чтения. */
@lombok.RequiredArgsConstructor
public final class Json {
  private final ObjectMapper mapper;

  public String write(Object state) {
    try {
      return mapper.writeValueAsString(state);
    } catch (JsonProcessingException ex) {
      throw new IllegalArgumentException(ex);
    }
  }

  public <T> T read(String text, Class<T> type) {
    try {
      return mapper.readValue(text, type);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
  }
}
