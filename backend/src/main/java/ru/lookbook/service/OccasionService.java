package ru.lookbook.service;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Occasion;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;

/** Определяет требования к образу для каждого мероприятия. */
@Service
class OccasionService {
  /** Предпочтительные стили, вещи и советы для мероприятия. */
  record Theme(
      List<Style> styles,
      boolean outer,
      String top,
      String bottom,
      String shoes,
      String detail,
      String tip,
      String accent) {}

  /** Возвращает приоритеты стилей, типы вещей и подсказки для мероприятия. */
  Theme theme(Occasion event) {
    return switch (event) {
      case CONCERT ->
          new Theme(
              List.of(Style.BOLD, Style.CASUAL),
              true,
              "top",
              "jeans",
              "boots",
              "chain",
              "Оставьте руки свободными. Для танцпола подойдёт компактная сумка через плечо.",
              "Металл добавит контраст к тёмным тканям.");
      case CAFE ->
          new Theme(
              List.of(Style.CASUAL, Style.CLASSIC),
              false,
              "shirt",
              "jeans",
              "sneakers",
              "scarf",
              "Сделайте одну вещь цветовым акцентом, остальные подберите в спокойных тонах.",
              "Повяжите платок на шею или на ручку сумки.");
      case WALK ->
          new Theme(
              List.of(Style.SPORT, Style.CASUAL),
              true,
              "tee",
              "jeans",
              "sneakers",
              "cap",
              "Для долгой прогулки выбирайте обувь, в которой удобно пройти весь маршрут.",
              "Козырёк пригодится в солнечный день.");
      case OFFICE ->
          new Theme(
              List.of(Style.CLASSIC, Style.CASUAL),
              false,
              "shirt",
              "pants",
              "boots",
              "belt",
              "Выберите лаконичные линии и спокойную палитру. Учитывайте дресс-код офиса.",
              "Ремень подчеркнёт линию талии.");
      case DATE ->
          new Theme(
              List.of(Style.ROMANTIC, Style.EVENING),
              false,
              "shirt",
              "pants",
              "boots",
              "scarf",
              "Сделайте акцент на фактуре ткани и добавьте небольшую сумку.",
              "Мягкий платок сделает образ нежнее.");
      case PARTY ->
          new Theme(
              List.of(Style.EVENING, Style.BOLD),
              false,
              "top",
              "pants",
              "boots",
              "chain",
              "Сочетайте гладкую ткань с блестящей деталью. Одного украшения достаточно.",
              "Цепочка отразит свет и выделит линию шеи.");
    };
  }

  /** Проверяет доступность выбранного мероприятия в текущих настройках. */
  void requireEvent(Dto.Settings rules, Occasion event) {
    if (rules.events().stream().noneMatch(o -> o.id() == event && o.enabled())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Событие отключено. Обновите гардероб и выберите другое.");
    }
  }
}
