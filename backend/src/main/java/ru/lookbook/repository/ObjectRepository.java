package ru.lookbook.repository;

/** Задаёт контракт хранилища двоичных объектов. */
public interface ObjectRepository {
  /** Записывает содержимое по указанному ключу. */
  void put(String bucket, String key, byte[] bytes);

  /** Возвращает байты сохранённого объекта. */
  byte[] read(String bucket, String key);

  /** Удаляет содержимое по ключу. */
  void remove(String bucket, String key);
}
