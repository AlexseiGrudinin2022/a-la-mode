package ru.platform;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Преобразует типизированные снимки состояния для хранения и чтения. */
@lombok.RequiredArgsConstructor
public final class Json {
  private final ObjectMapper mapper;

  public String write(final Object state) {
    try {
      return mapper.writeValueAsString(state);
    } catch (final JacksonException ex) {
      throw new IllegalArgumentException(ex);
    }
  }

  public <T> T read(final String text, final Class<T> type) {
    try {
      return mapper.readValue(text, type);
    } catch (final JacksonException ex) {
      throw new IllegalStateException(ex);
    }
  }
}
