package ru.lookbook.service;

import static ru.lookbook.service.SettingsValidationService.categories;
import static ru.lookbook.service.SettingsValidationService.offers;
import static ru.lookbook.service.SettingsValidationService.weather;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.CategoryIcon;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Administration;
import ru.lookbook.dto.Dto.Category;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.repository.SettingsRepository;
import ru.platform.Json;
import ru.platform.Peer;

/** Управляет общей конфигурацией и начальным набором значений приложения. */
@Service
public class SettingsService {
  private final SettingsRepository repository;
  private final Settings defaults;
  private final EventValidationService validation;
  private final Json json;
  private final Peer peer;

  public SettingsService(
      SettingsRepository repository,
      Json json,
      Peer peer,
      ProductCatalogService products,
      OccasionService occasions,
      EventValidationService validation) {
    this.repository = repository;
    this.peer = peer;
    this.json = json;
    this.validation = validation;
    var categories =
        Arrays.stream(Group.values())
            .map(
                group ->
                    new Category(
                        group.name(),
                        group.label,
                        CategoryIcon.valueOf(group.name()),
                        Arrays.stream(Kind.values()).filter(k -> k.group == group).toList()))
            .toList();
    defaults =
        new Settings(
            0L,
            categories,
            SeasonalStyleService.DEFAULTS,
            occasions.defaults(),
            products.defaults(),
            3,
            true);
  }

  /** Сохраняет правки администратора и добавляет новые артикулы после обновления. */
  public Mono<Settings> current() {
    return repository
        .current()
        .map(
            row ->
                row.payload() == null
                    ? defaults
                    : updatedCatalog(json.read(row.payload(), Settings.class)));
  }

  private Settings updatedCatalog(Settings saved) {
    var present = saved.offers().stream().map(Dto.Offer::id).collect(Collectors.toSet());
    var offers = new ArrayList<>(saved.offers());
    defaults.offers().stream().filter(o -> !present.contains(o.id())).forEach(offers::add);
    return new Settings(
        saved.revision(),
        saved.categories(),
        saved.weather(),
        saved.events(),
        List.copyOf(offers),
        saved.limit(),
        saved.registration());
  }

  private Mono<Administration> admin(Settings rules) {
    return peer.get("weather-service", "/internal/v1/configured", 0, Boolean.class)
        .onErrorReturn(false)
        .map(configured -> new Administration(rules, defaults, configured));
  }

  public Mono<Administration> administration() {
    return current().flatMap(this::admin);
  }

  public Mono<Administration> change(Settings edit) {
    return current()
        .flatMap(
            old -> {
              if (!edit.revision().equals(old.revision())) {
                throw conflict();
              }
              return peer.get("auth-service", "/internal/v1/audience", 0, Long[].class)
                  .map(users -> validate(edit, old, Arrays.asList(users)))
                  .flatMap(
                      next -> {
                        Mono<Void> check =
                            next.weather().city().equals(old.weather().city())
                                ? Mono.empty()
                                : peer.get(
                                        "weather-service",
                                        "/internal/v1/normal?city="
                                            + UriUtils.encodeQueryParam(
                                                next.weather().city(),
                                                java.nio.charset.StandardCharsets.UTF_8),
                                        0,
                                        Dto.Weather.class)
                                    .then();
                        return check
                            .then(repository.update(old.revision(), json.write(next)))
                            .filter(Boolean::booleanValue)
                            .switchIfEmpty(Mono.error(conflict()))
                            .flatMap(ok -> admin(next));
                      });
            });
  }

  private ResponseStatusException conflict() {
    return new ResponseStatusException(
        HttpStatus.CONFLICT, "Настройки уже изменились. Откройте меню заново.");
  }

  private Settings validate(Settings edit, Settings old, List<Long> users) {
    return new Settings(
        old.revision() + 1,
        categories(edit.categories(), old.categories()),
        weather(edit.weather()),
        validation.validate(edit.events(), old, defaults, users),
        offers(edit.offers(), defaults),
        edit.limit(),
        edit.registration());
  }
}
