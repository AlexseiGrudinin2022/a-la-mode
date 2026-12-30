package ru.lookbook.entity;

import java.util.UUID;

/** Отложенное изменение. После публикации остаётся только ключ повтора. */
public record Operation(UUID id, long owner, String changes, Long item) {}
