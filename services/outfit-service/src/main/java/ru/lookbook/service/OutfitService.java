package ru.lookbook.service;

import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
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
public class OutfitService implements ru.platform.EventHandler {
  private final WardrobeClient wardrobe;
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

  public Mono<Dto.Look> generate(long owner, Dto.Plan plan) {
    return Mono.zip(
        settings.current(),
        wardrobe.all(owner, plan.demo()),
        (rules, all) -> {
          var event = occasions.requireEvent(rules, plan.occasion(), owner);
          var weather = conditions(event, plan.season(), plan.temperature(), rules);

          var selected = selection.select(all, plan, event, weather);
          return advice.describe(rules, null, event, selected, all, weather);
        });
  }

  public Mono<Dto.Look> save(long owner, Dto.Save request) {
    return wardrobe
        .all(owner, request.demo())
        .flatMap(
            all ->
                settings
                    .current()
                    .flatMap(
                        rules -> {
                          var event = occasions.requireEvent(rules, request.occasion(), owner);

                          var items = resolve(request.items(), all);
                          var groups =
                              items.stream().map(i -> i.kind().group).collect(Collectors.toSet());
                          if (groups.size() != items.size()
                              || groups.contains(Group.DRESS)
                                  && (groups.contains(Group.UPPER)
                                      || groups.contains(Group.LOWER))) {
                            throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST, "Проверьте сочетание вещей.");
                          }
                          if (items.stream().anyMatch(i -> !OccasionService.accepts(event, i))
                              || !OccasionService.missing(event, items).isEmpty()) {
                            throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Состав не соответствует событию. Соберите образ заново.");
                          }

                          var weather =
                              conditions(event, request.season(), request.temperature(), rules);
                          var entry =
                              new Look(
                                  null,
                                  owner,
                                  request.demo(),
                                  request.occasion(),
                                  weather.season(),
                                  weather.temperature(),
                                  request.items());
                          return looks
                              .save(entry)
                              .switchIfEmpty(
                                  Mono.error(new ResponseStatusException(HttpStatus.CONFLICT)))
                              .map(id -> advice.describe(rules, id, event, items, all, weather));
                        }));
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

  public Mono<List<Dto.Look>> saved(long owner, boolean demo) {
    return Mono.zip(settings.current(), wardrobe.all(owner, demo))
        .flatMap(
            data -> {
              var ids = data.getT2().stream().map(Item::id).collect(Collectors.toSet());
              return looks
                  .list(owner, demo)
                  .filter(look -> ids.containsAll(look.getItems()))
                  .map(look -> savedLook(data.getT1(), data.getT2(), look))
                  .collectList();
            });
  }

  /** Оставляет владельцу вещи и коллаж при удалении события или отзыве доступа. */
  private Dto.Look savedLook(Dto.Settings rules, List<Item> all, Look look) {
    var items = resolve(look.getItems(), all);
    var event = occasions.find(rules, look.getOccasion(), look.getOwner());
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

  public Mono<Void> delete(long owner, long id) {
    return looks.delete(owner, id);
  }

  @Override
  public Mono<Void> handle(ru.platform.Event event) {
    return looks.invalidate(event.ownerId(), event.aggregateId());
  }
}
