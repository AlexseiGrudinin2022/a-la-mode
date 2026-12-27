package ru.lookbook.repository;

/** Задаёт контракт хранилища двоичных объектов. */
public interface ObjectRepository {
  /** Записывает содержимое по указанному ключу. */
  void put(String bucket, String key, byte[] bytes, String mediaType);

  /** Читает зарегистрированный файл или старый снимок при переносе. */
  default byte[] read(String bucket, String key) {
    return read(bucket, key, Integer.MAX_VALUE);
  }

  /** Ограничивает число байтов, считываемых из хранилища. */
  byte[] read(String bucket, String key, int limit);

  /** Удаляет содержимое по ключу. */
  void remove(String bucket, String key);
}
