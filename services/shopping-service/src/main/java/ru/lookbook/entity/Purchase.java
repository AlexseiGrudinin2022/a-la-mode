package ru.lookbook.entity;

/** Сохранённая позиция списка покупок. */
public record Purchase(long id, String product, boolean bought, String style, String air) {}
