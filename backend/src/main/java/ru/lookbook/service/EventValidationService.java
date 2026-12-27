package ru.lookbook.service;

import static ru.lookbook.service.SettingsValidationService.check;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.repository.AccountRepository;

/** Проверяет изменения конструктора и выдаёт постоянные ключи новым событиям. */
@Service
@RequiredArgsConstructor
class EventValidationService {
  private final AccountRepository accounts;

  /** Собирает проверенный список в выбранном администратором порядке. */
  List<EventRule> validate(List<EventRule> edits, Settings previous, Settings defaults) {
    var known = new HashSet<String>();
    previous.events().forEach(rule -> known.add(rule.id()));
    defaults.events().forEach(rule -> known.add(rule.id()));
    var products = new HashSet<String>();
    defaults.offers().forEach(product -> products.add(product.id()));
    var users = new HashSet<Long>();
    var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    var result = new ArrayList<EventRule>();
    for (var rule : edits) {
      String name = SettingsValidationService.name(rule.name());
      check(names.add(name), "Событие с таким названием уже есть.");
      String key = rule.id();
      if (key == null) {
        key = UUID.randomUUID().toString().replace("-", "");
      } else {
        check(known.remove(key), "Неизвестный или повторяющийся код события.");
      }
      validateSelections(rule);
      check(products.containsAll(rule.products()), "Проверьте товары события.");
      users.addAll(rule.users());
      result.add(named(rule, key, name, rule.enabled()));
    }
    check(result.stream().anyMatch(EventRule::enabled), "Включите хотя бы одно событие.");
    check(
        users.isEmpty() || accounts.findAllById(users).size() == users.size(),
        "Проверьте выбранных пользователей.");
    return List.copyOf(result);
  }

  private static void validateSelections(EventRule rule) {
    for (var list :
        List.of(
            rule.required(),
            rule.optional(),
            rule.accessories(),
            rule.styles(),
            rule.colors(),
            rule.products(),
            rule.users())) {
      check(list.size() == new HashSet<>(list).size(), "Уберите повторяющиеся значения.");
    }
    var required = rule.required();
    var optional = rule.optional();
    check(!required.isEmpty() || !optional.isEmpty(), "Выберите хотя бы одну группу одежды.");
    check(Collections.disjoint(required, optional), "Для группы можно выбрать только один режим.");
    check(
        !required.contains(Group.DRESS)
            || !(required.contains(Group.UPPER) || required.contains(Group.LOWER)),
        "Платье заменяет верх и низ. Выберите один вариант основы.");
    check(
        rule.accessories().stream().allMatch(k -> k.group == Group.ACCESSORY)
            && (rule.accessories().isEmpty()
                || required.contains(Group.ACCESSORY)
                || optional.contains(Group.ACCESSORY)),
        "Проверьте список аксессуаров.");
  }

  /** Сохраняет параметры под нормализованным именем и стабильным идентификатором. */
  static EventRule named(EventRule rule, String id, String name, boolean enabled) {
    return new EventRule(
        id,
        name,
        enabled,
        rule.icon(),
        rule.styles(),
        rule.colors(),
        rule.required(),
        rule.optional(),
        rule.accessories(),
        rule.weather(),
        rule.layer(),
        rule.tip().strip(),
        rule.products(),
        rule.automatic(),
        rule.users());
  }
}
