package ru.lookbook.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/** Ревизия личных категорий. Нулевая версия означает первое сохранение. */
@Table("folders")
public record FolderState(
    @Id @Column("owner_id") long owner, @Version long revision, String categories) {}
