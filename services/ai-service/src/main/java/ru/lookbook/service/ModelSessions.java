package ru.lookbook.service;

import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/** Открывает только нужные модели и переиспользует их в пределах одного снимка. */
@Slf4j
final class ModelSessions implements AutoCloseable {
  static final java.util.concurrent.atomic.AtomicInteger ACTIVE =
      new java.util.concurrent.atomic.AtomicInteger();
  private final Map<String, OrtSession> sessions = new HashMap<>();

  /** Имя модели передаёт распознаватель из констант приложения. */
  OrtSession get(final String model) throws OrtException {
    var session = sessions.get(model);
    if (session == null) {
      session = Inference.openSession(model);
      sessions.put(model, session);
      ACTIVE.incrementAndGet();
    }
    return session;
  }

  /** Освобождает все сеансы даже при ошибке одного из них. */
  @Override
  public void close() {
    for (final var session : sessions.values()) {
      try {
        session.close();
      } catch (final OrtException error) {
        log.warn("Ошибка закрытия сеанса ONNX", error);
      }
    }
    log.debug("Завершена обработка ONNX, сеансов {}", sessions.size());
    ACTIVE.addAndGet(-sessions.size());
    sessions.clear();
  }
}
