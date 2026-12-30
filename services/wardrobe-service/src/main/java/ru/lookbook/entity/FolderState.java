package ru.lookbook.entity;

/** Ревизия личных категорий. Пустое содержимое означает наследование. */
public record FolderState(long revision, String categories) {}
