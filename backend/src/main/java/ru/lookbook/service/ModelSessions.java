package ru.lookbook.service;

import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/** Открывает только нужные модели и переиспользует их в пределах одного снимка. */
@Slf4j
final class ModelSessions implements AutoCloseable {
  private final Map<String, OrtSession> sessions = new HashMap<>();

  /** Имя модели передаёт распознаватель из констант приложения. */
  OrtSession get(String model) throws OrtException {
    var session = sessions.get(model);
    if (session == null) {
      session = ImageTensor.openSession(model);
      sessions.put(model, session);
    }
    return session;
  }

  /** Освобождает все сеансы даже при ошибке одного из них. */
  @Override
  public void close() {
    for (var session : sessions.values()) {
      try {
        session.close();
      } catch (OrtException error) {
        log.warn("Ошибка закрытия сеанса ONNX", error);
      }
    }
    log.debug("Завершена обработка ONNX, сеансов {}", sessions.size());
    sessions.clear();
  }
}
