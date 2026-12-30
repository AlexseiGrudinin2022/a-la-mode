package ru.platform;

import java.time.Instant;
import java.util.UUID;

/** Удаление вещи — единственное завершающее событие агрегата в версии 1. */
public record Event(
    UUID eventId,
    String type,
    int schemaVersion,
    String source,
    String target,
    Instant occurredAt,
    UUID correlationId,
    long aggregateId,
    long aggregateVersion,
    long ownerId,
    GarmentDeleted payload) {
  public static final String SOURCE = "wardrobe-service",
      MEDIA = "media-service",
      OUTFIT = "outfit-service";

  /** Минимальные сведения для отзыва фотографии. */
  public record GarmentDeleted(UUID photoId) {}

  public static Event deletion(
      final long owner,
      final long item,
      final UUID photo,
      final String target,
      final UUID correlation) {
    return new Event(
        UUID.randomUUID(),
        "GarmentDeleted",
        1,
        SOURCE,
        target,
        Instant.now(),
        correlation,
        item,
        1,
        owner,
        new GarmentDeleted(photo));
  }

  public boolean validFor(final String app) {
    return SOURCE.equals(source)
        && app.equals(target)
        && "GarmentDeleted".equals(type)
        && schemaVersion == 1
        && aggregateVersion == 1
        && eventId != null
        && aggregateId > 0
        && ownerId > 0
        && payload != null
        && payload.photoId != null;
  }
}
