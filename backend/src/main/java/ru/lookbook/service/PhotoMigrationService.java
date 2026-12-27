package ru.lookbook.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.lookbook.repository.PhotoImportRepository;
import ru.lookbook.repository.PhotoRepository;

/**
 * Переносит прежние файлы перед загрузкой демопримеров. Завершённые записи не обрабатываются
 * повторно.
 */
@Service
@RequiredArgsConstructor
@Order(-1)
@Slf4j
public class PhotoMigrationService implements ApplicationRunner {
  private final PhotoImportRepository imports;
  private final PhotoRepository photos;
  private final PhotoHistoryService history;
  private final ImageStorageService storage;
  private final TransactionTemplate tx;

  /** Обрабатывает по одному снимку на транзакцию для возобновления переноса после остановки. */
  @Override
  public void run(ApplicationArguments arguments) {
    var pending = imports.pendingIds();
    for (var id : pending) {
      tx.executeWithoutResult(status -> migrate(id));
    }
    if (!pending.isEmpty()) {
      log.info("Перенесено и проверено снимков: {}", pending.size());
    }
  }

  /** Сверяет новую копию перед удалением старого адреса или содержимого из очереди. */
  private void migrate(UUID id) {
    var source = imports.findById(id).orElseThrow();
    var photo = photos.findById(id).orElseThrow();
    byte[] data =
        source.getObjectKey() == null
            ? source.getContent()
            : storage.migrate(source.getObjectKey());
    history.initialize(photo, data);
    imports.delete(source);
  }
}
