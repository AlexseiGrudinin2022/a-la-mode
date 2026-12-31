package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Объединяет советы администратора, недостающие группы одежды и рекомендации магазинов. */
@RequiredArgsConstructor
@Service
class OutfitAdviceService {
  private final OutfitPurchaseService purchases;
  private final SeasonalStyleService climate;

  /** Объясняет состав и отделяет рекомендации от обязательных для сохранения групп. */
  Dto.Look describe(
      final Dto.Settings rules,
      final Long id,
      final EventRule event,
      final List<Item> items,
      final List<Item> all,
      final Conditions weather) {
    final var suggestions = purchases.suggest(rules, event, items, all, weather);
    final String tip =
        weather.season() == null
            ? event.tip()
            : (climate.advice(weather, items) + " " + event.tip()).strip();
    return new Dto.Look(
        id,
        event.id(),
        tip,
        items,
        suggestions,
        id == null ? OccasionService.missing(event, items) : List.of(),
        weather.season(),
        weather.temperature());
  }
}
