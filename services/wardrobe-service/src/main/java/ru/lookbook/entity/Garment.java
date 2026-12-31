package ru.lookbook.entity;

import java.util.UUID;
import lombok.With;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Catalog.Style;

/** Свойства вещи в хранилище гардероба. */
@Table("garments")
public record Garment(
    @Id Long id,
    @Column("owner_id") long owner,
    boolean demo,
    @Column("photo") UUID photoId,
    @With UUID operation,
    String name,
    Kind kind,
    Color color,
    Style style,
    Presentation presentation,
    @Column("category") String categoryId,
    boolean favorite) {}
