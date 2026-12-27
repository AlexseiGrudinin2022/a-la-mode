package ru.lookbook.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventOption;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;

/** Определяет доступные пользователю события и проверяет состав комплекта. */
@Service
class OccasionService {
  private static final String RESOURCE = "occasions.json";
  private final List<EventRule> defaults;

  OccasionService(ObjectMapper json) throws IOException {
    var resource = new ClassPathResource(RESOURCE);
    defaults = List.of(json.readValue(resource.getContentAsByteArray(), EventRule[].class));
  }

  /** Возвращает исходные шаблоны для первой установки и восстановления. */
  List<EventRule> defaults() {
    return defaults;
  }

  /** Дополняет настройки ранних версий, сохраняя пользовательское название и видимость. */
  EventRule upgrade(EventRule rule) {
    if (rule.icon() != null) {
      return rule;
    }
    var original =
        defaults.stream().filter(e -> e.id().equals(rule.id())).findFirst().orElseThrow();
    return EventValidationService.named(original, rule.id(), rule.name(), rule.enabled());
  }

  private boolean allowed(EventRule rule, long account) {
    return rule.enabled() && (rule.users().isEmpty() || rule.users().contains(account));
  }

  /** Исключает скрытые события и не раскрывает аудиторию другим пользователям. */
  List<EventOption> available(Dto.Settings settings) {
    long account = CurrentUser.id();
    return settings.events().stream()
        .filter(rule -> allowed(rule, account))
        .map(rule -> new EventOption(rule.id(), rule.name(), rule.icon(), rule.weather()))
        .toList();
  }

  /** Ищет доступное событие, в том числе при просмотре сохранённых образов. */
  Optional<EventRule> find(Dto.Settings settings, String id) {
    long account = CurrentUser.id();
    return settings.events().stream()
        .filter(rule -> rule.id().equals(id) && allowed(rule, account))
        .findFirst();
  }

  /** Применяет одинаковую проверку доступа при генерации и сохранении. */
  EventRule requireEvent(Dto.Settings settings, String id) {
    return find(settings, id)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Событие недоступно. Обновите гардероб и выберите другое."));
  }

  /** Проверяет группу одежды и перечень подходящих видов аксессуаров. */
  static boolean accepts(EventRule rule, Item item) {
    var group = item.kind().group;
    return (rule.required().contains(group) || rule.optional().contains(group))
        && (group != Group.ACCESSORY
            || rule.accessories().isEmpty()
            || rule.accessories().contains(item.kind()));
  }

  /** Возвращает названия обязательных групп, для которых не нашлось вещей. */
  static List<String> missing(EventRule rule, List<Item> items) {
    return rule.required().stream()
        .filter(g -> items.stream().noneMatch(i -> i.kind().group == g))
        .map(g -> g.label)
        .toList();
  }
}
