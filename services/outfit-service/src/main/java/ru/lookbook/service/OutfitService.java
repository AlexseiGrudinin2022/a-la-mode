package ru.lookbook.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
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
      final EventRule event,
      final Season season,
      final Integer temperature,
      final Dto.Settings rules) {
    return event.weather()
        ? climate.conditions(season, temperature, rules.weather())
        : new Conditions(null, null, Air.MILD);
  }

  public Mono<Dto.Look> generate(final long owner, final Dto.Plan plan) {
    return Mono.zip(
        settings.current(),
        wardrobe.all(owner, plan.demo()),
        (rules, all) -> {
          final var event = occasions.requireEvent(rules, plan.occasion(), owner);
          final var weather = conditions(event, plan.season(), plan.temperature(), rules);

          final var selected = selection.select(all, plan, event, weather);
          return advice.describe(rules, null, event, selected, all, weather);
        });
  }

  public Mono<Dto.Look> save(final long owner, final Dto.Save request) {
    return Mono.zip(wardrobe.all(owner, request.demo()), settings.current())
        .flatMap(
            input -> {
              final var all = input.getT1();
              final var rules = input.getT2();
              final var event =
                  occasions.requireEvent(rules, request.occasion(), owner);

              final var items = new Inventory(all).require(request.items());
              final var groups =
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

              final var weather =
                  conditions(event, request.season(), request.temperature(), rules);
              final var entry =
                  new Look(
                      null,
                      owner,
                      request.demo(),
                      request.occasion(),
                      weather.season(),
                      weather.temperature(),
                      request.items());
              return looks
                  .store(entry)
                  .switchIfEmpty(
                      Mono.error(new ResponseStatusException(HttpStatus.CONFLICT)))
                  .map(id -> advice.describe(rules, id, event, items, all, weather));
            });
  }

  /** Один индекс на запрос. Порядок вещей определяет сохранённый комплект. */
  private record Inventory(List<Item> all, Map<Long, Item> byId) {
    Inventory(final List<Item> all) {
      this(all, all.stream().collect(Collectors.toMap(Item::id, item -> item)));
    }

    boolean contains(final List<Long> ids) {
      return byId.keySet().containsAll(ids);
    }

    List<Item> select(final List<Long> ids) {
      return ids.stream().map(byId::get).toList();
    }

    List<Item> require(final List<Long> ids) {
      if (!contains(ids)) {
        throw new ResponseStatusException(
            HttpStatus.CONFLICT, "Состав гардероба изменился. Обновите страницу.");
      }
      return select(ids);
    }
  }

  public Flux<Dto.Look> saved(final long owner, final boolean demo) {
    return settings.current()
        .flatMapMany(
            rules -> {
              // Запрашиваем гардероб только при первом образе. Кеш живёт в пределах подписки.
              final var inventory = Mono.defer(() -> wardrobe.all(owner, demo)).map(Inventory::new).cache();
              return looks.findByOwnerAndDemoOrderByIdDesc(owner, demo)
                  .concatMap(
                      look -> inventory
                          .filter(index -> index.contains(look.getItems()))
                          .map(index -> savedLook(rules, index, look)));
            });
  }

  /** Оставляет владельцу вещи и коллаж при удалении события или отзыве доступа. */
  private Dto.Look savedLook(final Dto.Settings rules, final Inventory inventory, final Look look) {
    final var items = inventory.select(look.getItems());
    final var event = occasions.find(rules, look.getOccasion(), look.getOwner());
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
    final var weather =
        look.getSeason() == null
            ? new Conditions(null, null, Air.MILD)
            : conditions(event.get(), look.getSeason(), look.getTemperature(), rules);
    return advice.describe(rules, look.getId(), event.get(), items, inventory.all(), weather);
  }

  public Mono<Void> delete(final long owner, final long id) {
    return looks.deleteByOwnerAndId(owner, id);
  }

  @Override
  public Mono<Void> handle(final ru.platform.Event event) {
    return looks.invalidate(event.ownerId(), event.aggregateId());
  }
}
