package ru.lookbook.entity;

import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/** Отложенное изменение. После публикации остаётся только ключ повтора. */
@Table("operations")
public record Operation(
    @Id UUID id,
    @Column("owner_id") long owner,
    @Column("request_key") String requestKey,
    String changes,
    Long item) {}
