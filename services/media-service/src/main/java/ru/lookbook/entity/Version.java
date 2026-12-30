package ru.lookbook.entity;

import java.util.UUID;

/** Версия исходного снимка без вычисляемого представления. */
public record Version(
    UUID photo, int number, java.time.Instant savedAt, String mediaType, StoredFile file) {}
