package ru.lookbook.service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.entity.Look;
import ru.lookbook.repository.LookRepository;
import ru.lookbook.service.SeasonalStyleService.Conditions;

/** Координирует генерацию, сохранение и чтение личных образов. */
@RequiredArgsConstructor
@Service
@Transactional
public class OutfitService {
  private final WardrobeService wardrobe;
  private final OccasionService occasions;
  private final OutfitSelectionService selection;
  private final OutfitAdviceService advice;
  private final LookRepository looks;
  private final SeasonalStyleService climate;
  private final SettingsService settings;

  private Conditions conditions(
      EventRule event, Season season, Integer temperature, Dto.Settings rules) {
    return event.weather()
        ? climate.conditions(season, temperature, rules.weather())
        : new Conditions(null, null, Air.MILD);
  }

  /** Согласует мероприятие и погоду с настройками, затем подбирает вещи и советы. */
  @Transactional(readOnly = true)
  public Dto.Look generate(Dto.Plan plan) {
    var rules = settings.current();
    var event = occasions.requireEvent(rules, plan.occasion());
    var weather = conditions(event, plan.season(), plan.temperature(), rules);
    var all = wardrobe.all(plan.demo());
    var selected = selection.select(all, plan, event, weather);
    return advice.describe(rules, null, event, selected, all, weather);
  }

  /** Проверяет принадлежность выбранных вещей и сохраняет состав образа. */
  public Dto.Look save(Dto.Save request) {
    var rules = settings.current();
    var event = occasions.requireEvent(rules, request.occasion());
    var all = wardrobe.all(request.demo());
    var items = resolve(request.items(), all);
    var groups = items.stream().map(i -> i.kind().group).collect(Collectors.toSet());
    if (groups.size() != items.size()
        || groups.contains(Group.DRESS)
            && (groups.contains(Group.UPPER) || groups.contains(Group.LOWER))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте сочетание вещей.");
    }
    if (items.stream().anyMatch(i -> !OccasionService.accepts(event, i))
        || !OccasionService.missing(event, items).isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Состав не соответствует событию. Соберите образ заново.");
    }
    var entity = new Look();
    entity.setOwnerId(CurrentUser.id());
    entity.setDemo(request.demo());
    var weather = conditions(event, request.season(), request.temperature(), rules);
    entity.setSeason(weather.season());
    entity.setTemperature(weather.temperature());
    entity.setOccasion(request.occasion());
    entity.setItems(new ArrayList<>(request.items()));
    return advice.describe(rules, looks.save(entity).getId(), event, items, all, weather);
  }

  /** Восстанавливает выбранные вещи владельца по идентификаторам. */
  private List<Item> resolve(List<Long> ids, List<Item> all) {
    var byId = all.stream().collect(Collectors.toMap(Item::id, item -> item));
    if (!byId.keySet().containsAll(ids)) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Состав гардероба изменился. Обновите страницу.");
    }
    return ids.stream().map(byId::get).toList();
  }

  /** Загружает сохранённые образы в выбранном режиме. */
  @Transactional(readOnly = true)
  public List<Dto.Look> saved(boolean demo) {
    var rules = settings.current();
    var all = wardrobe.all(demo);
    return looks.findByOwnerIdAndDemoOrderByIdDesc(CurrentUser.id(), demo).stream()
        .map(look -> savedLook(rules, all, look))
        .toList();
  }

  /** Оставляет владельцу вещи и коллаж при удалении события или отзыве доступа. */
  private Dto.Look savedLook(Dto.Settings rules, List<Item> all, Look look) {
    var items = resolve(look.getItems(), all);
    var event = occasions.find(rules, look.getOccasion());
    if (event.isEmpty()) {
      return new Dto.Look(
          look.getId(),
          "",
          "Событие больше недоступно.",
          items,
          List.of(),
          List.of(),
          look.getSeason(),
          look.getTemperature());
    }
    var weather =
        look.getSeason() == null
            ? new Conditions(null, null, Air.MILD)
            : conditions(event.get(), look.getSeason(), look.getTemperature(), rules);
    return advice.describe(rules, look.getId(), event.get(), items, all, weather);
  }

  /** Удаляет образ по идентификатору и владельцу. */
  public void delete(long id) {
    looks.deleteByIdAndOwnerId(id, CurrentUser.id());
  }
}
