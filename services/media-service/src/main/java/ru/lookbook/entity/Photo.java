package ru.lookbook.entity;

import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** Владелец снимка, общий для всех его версий. */
@Table("photos")
public record Photo(@Id UUID id, long ownerId) {}
