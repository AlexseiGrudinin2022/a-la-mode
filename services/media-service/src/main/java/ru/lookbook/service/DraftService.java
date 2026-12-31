package ru.lookbook.service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Хранит временные снимки в памяти с ограничением количества и срока жизни. */
@Service
public class DraftService {
  static final int CAPACITY = 128;
  private static final Duration TTL = Duration.ofMinutes(30);
  private final java.time.Clock clock;

  public DraftService() {
    this(java.time.Clock.systemUTC());
  }

  DraftService(final java.time.Clock clock) {
    this.clock = clock;
  }

  /** Снимок владельца со сроком хранения. */
  private record Draft(long owner, byte[] data, Instant expires) {}

  private final SequencedMap<UUID, Draft> drafts = new LinkedHashMap<>();

  /** Кладёт снимок в конец очереди и при необходимости освобождает старейшее место. */
  synchronized void put(final long owner, final UUID id, final byte[] data) {

    purge();
    if (drafts.size() >= CAPACITY && !drafts.containsKey(id)) {
      drafts.pollFirstEntry();
    }
    drafts.putLast(id, new Draft(owner, data, clock.instant().plus(TTL)));
  }

  /**
   * Возвращает только действующий черновик текущего пользователя.
   *
   * @param id идентификатор временного снимка
   * @return байты изображения
   * @throws ResponseStatusException если снимок просрочен, удалён или принадлежит другому
   *     пользователю.
   */
  public synchronized byte[] draft(final long owner, final UUID id) {
    purge();
    final var draft = drafts.get(id);
    if (draft == null || draft.owner() != owner) {
      throw new ResponseStatusException(HttpStatus.GONE, "Загрузите фотографию заново.");
    }
    return draft.data;
  }

  /** Удаляет записи с истёкшим сроком хранения. */
  private void purge() {
    final var now = clock.instant();
    drafts.values().removeIf(d -> !d.expires.isAfter(now));
  }
}
