package ru.lookbook.entity;

/** Закрытый адрес файла и параметры проверки. */
public record StoredFile(
    long ownerId, String bucket, String objectKey, String checksum, int bytes) {}
