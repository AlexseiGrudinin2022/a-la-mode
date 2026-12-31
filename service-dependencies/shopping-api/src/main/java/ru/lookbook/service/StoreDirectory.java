package ru.lookbook.service;

import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Порядок магазинов задаёт владелец сервера. Первый доступен даже при отказе сервиса каталогов. */
@Component
public class StoreDirectory {
  private final List<Marketplace> enabled;

  public StoreDirectory(@Value("${market.stores:ozon}") final String stores) {
    enabled = Arrays.stream(stores.split(",", -1)).map(String::strip).map(StoreDirectory::parse).distinct().toList();
  }

  private static Marketplace parse(final String id) {
    return Arrays.stream(Marketplace.values())
        .filter(store -> store.matches(id))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Проверьте MARKETPLACES. Неизвестный магазин " + id));
  }

  List<Marketplace> enabled() {
    return enabled;
  }

  Marketplace primary() {
    return enabled.getFirst();
  }

  List<String> labels() {
    return enabled.stream().map(store -> store.label).toList();
  }

  /** Принимает идентификатор или отображаемое название подключённого магазина. */
  Marketplace require(final String id) {
    return enabled.stream()
        .filter(store -> store.matches(id))
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Магазин не подключён."));
  }
}
