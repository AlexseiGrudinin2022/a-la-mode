package ru.lookbook.entity;

import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** Подтверждение единственной публикации пакета фотографий владельца. */
@Table("reservations")
public record PhotoReservation(@Id UUID operation, long ownerId) {}
