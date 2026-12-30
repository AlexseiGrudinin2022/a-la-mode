package ru.lookbook.service;

import java.util.Arrays;
import java.util.EnumMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Config;
import ru.lookbook.dto.Dto.Option;
import ru.lookbook.repository.GarmentRepository;
import ru.platform.Peer;

/** Формирует настройки гардероба для текущего пользователя. */
@RequiredArgsConstructor
@Service
public class CatalogConfigService {
  private final GarmentRepository garments;

  private final Peer peer;
  private final FolderService categories;

  public Mono<Config> config(long owner) {
    return categories
        .settings(owner)
        .flatMap(
            rules -> {
              String city = Seasons.fallbackCity(rules.weather().city());
              var normal =
                  peer.get(
                          "weather-service",
                          "/internal/v1/normal?city="
                              + org.springframework.web.util.UriUtils.encodeQueryParam(
                                  city, java.nio.charset.StandardCharsets.UTF_8),
                          owner,
                          Dto.Weather.class)
                      .onErrorReturn(
                          new Dto.Weather(
                              city,
                              estimate(),
                              Seasons.currentSeason(),
                              "",
                              estimate(),
                              "NORMAL",
                              java.time.LocalDate.now().toString(),
                              3600));
              return Mono.zip(
                      categories.current(owner, rules), garments.count(owner, false), normal)
                  .map(
                      data -> {
                        var personal = data.getT1();
                        var weather = rules.weather();
                        var folders = new EnumMap<Kind, String>(Kind.class);

                        personal
                            .categories()
                            .forEach(c -> c.kinds().forEach(k -> folders.put(k, c.id())));
                        return new Config(
                            Arrays.stream(Kind.values())
                                .map(
                                    k -> new Option(k.name(), k.label, folders.getOrDefault(k, "")))
                                .toList(),
                            Arrays.stream(Color.values())
                                .map(c -> new Option(c.name(), c.label, c.hex))
                                .toList(),
                            Arrays.stream(Style.values())
                                .map(s -> new Option(s.name(), s.label, null))
                                .toList(),
                            rules.events().stream()
                                .filter(
                                    e ->
                                        e.enabled()
                                            && (e.users().isEmpty() || e.users().contains(owner)))
                                .map(
                                    e ->
                                        new Dto.EventOption(
                                            e.id(), e.name(), e.icon(), e.weather()))
                                .toList(),
                            data.getT2() > 0,
                            weather.season() == null ? Seasons.currentSeason() : weather.season(),
                            personal.categories(),
                            Seasons.fallbackCity(weather.city()),
                            weather.temperature(),
                            rules.revision(),
                            personal.version(),
                            personal.inherited(),
                            data.getT3());
                      });
            });
  }

  private int estimate() {
    return switch (Seasons.currentSeason()) {
      case WINTER -> -7;
      case SPRING, AUTUMN -> 8;
      case SUMMER -> 20;
    };
  }
}
