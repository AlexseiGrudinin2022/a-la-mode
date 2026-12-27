package ru.lookbook.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import ru.lookbook.entity.PendingDeletion;
import ru.lookbook.repository.DeletionRepository;
import ru.lookbook.repository.ObjectRepository;

/** Согласует удаление из MinIO с результатом транзакции и повторяет незавершённые операции. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ObjectCleanupService {
  private static final int PAGE_SIZE = 100;
  private final ObjectRepository objects;
  private final DeletionRepository queue;
  private final ApplicationEventPublisher events;

  /** Адрес, который следует убрать после успешного изменения данных. */
  record Obsolete(long id) {}

  /** Адрес новой загрузки на случай отката транзакции. */
  record Upload(String bucket, String key) {}

  /** Записывает намерение удалить объект в той же транзакции, что и изменение ссылок. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void enqueue(String bucket, String key) {
    var task = queue.save(new PendingDeletion(bucket, key));
    events.publishEvent(new Obsolete(task.getId()));
  }

  /** Помечает новую загрузку для очистки в случае отмены сохранения. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void track(String bucket, String key) {
    events.publishEvent(new Upload(bucket, key));
  }

  /** Сохраняет задание на очистку вне отменённой транзакции. */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void rollback(Upload uploaded) {
    remove(queue.save(new PendingDeletion(uploaded.bucket(), uploaded.key())));
  }

  /** После фиксации удаляет ровно тот файл, на который больше нет ссылок. */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void committed(Obsolete event) {
    queue.findById(event.id()).ifPresent(this::remove);
  }

  /** Подбирает задания, оставшиеся после прерывания процесса или недоступности MinIO. */
  @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
  public void retry() {
    queue.findAll(PageRequest.of(0, PAGE_SIZE)).forEach(this::remove);
  }

  /** Повторное удаление ключа безопасно, поскольку адреса файлов не переиспользуются. */
  private void remove(PendingDeletion task) {
    try {
      objects.remove(task.getBucket(), task.getObjectKey());
      queue.deleteById(task.getId());
    } catch (RuntimeException e) {
      log.warn("Очистка объекта отложена, задание {}", task.getId(), e);
    }
  }
}
