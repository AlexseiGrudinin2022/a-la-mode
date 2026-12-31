package ru.lookbook.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import reactor.core.publisher.Mono;

/** Объединяет только одновременно выполняющиеся запросы, не сохраняя их результаты и ошибки. */
final class PendingRequests<K, V> {
  private final ConcurrentMap<K, Mono<V>> pending = new ConcurrentHashMap<>();

  /** До уведомления подписчиков освобождает ключ, чтобы повторный запрос заново проверил кеш. */
  Mono<V> share(final K key, final Supplier<Mono<V>> request) {
    return Mono.defer(
        () ->
            pending.computeIfAbsent(
                key, k -> Mono.defer(request).doOnTerminate(() -> pending.remove(k)).cache()));
  }
}
