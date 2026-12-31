package ru.lookbook.repository;

import reactor.core.publisher.Mono;

/** Асинхронный контракт хранилища двоичных объектов. */
public interface ObjectRepository {
  /** Подтверждает завершение записи. */
  Mono<Void> put(String bucket, String key, byte[] bytes, String mediaType);

  /** Читает не более указанного числа байтов. */
  Mono<byte[]> read(String bucket, String key, int limit);

  /** Подтверждает удаление объекта по ключу. */
  Mono<Void> remove(String bucket, String key);
}
