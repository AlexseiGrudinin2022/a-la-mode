package ru.lookbook.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** Сохранённая позиция личного или демонстрационного списка покупок. */
@Table("purchases")
public record Purchase(
    @Id long id, long ownerId, boolean demo, String product, boolean bought, String style, String air) {}
