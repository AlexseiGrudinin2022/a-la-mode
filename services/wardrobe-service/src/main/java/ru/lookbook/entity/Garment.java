package ru.lookbook.entity;

import java.util.UUID;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Presentation;
import ru.lookbook.dto.Catalog.Style;

/** Свойства вещи в хранилище гардероба. */
public record Garment(
    Long id,
    long owner,
    boolean demo,
    UUID photoId,
    String name,
    Kind kind,
    Color color,
    Style style,
    Presentation presentation,
    String categoryId,
    boolean favorite) {}
