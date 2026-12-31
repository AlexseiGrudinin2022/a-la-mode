package ru.lookbook.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto.CatalogResult;
import ru.lookbook.dto.Dto.Listing;

/** Маршрутизирует запрос без подстановки другого источника при отказе выбранного магазина. */
@Slf4j
@Service
public class MarketplaceService {
  private static final int MAX_QUERY = 512;
  private static final int MAX_ITEMS = 100;
  private final StoreDirectory stores;
  private final Map<Marketplace, CatalogProvider> providers;

  MarketplaceService(final StoreDirectory stores, final List<CatalogProvider> adapters) {
    this.stores = stores;
    providers = adapters.stream().collect(Collectors.toUnmodifiableMap(CatalogProvider::store, Function.identity()));
    for (final var store : stores.enabled()) {
      if (!providers.containsKey(store)) {
        throw new IllegalStateException("Нет адаптера для " + store.label);
      }
    }
  }

  /** Отделяет пустую выдачу от временного ограничения и технического сбоя магазина. */
  public Mono<CatalogResult> find(final String store, final String query) {
    if (query == null || query.isBlank() || query.length() > MAX_QUERY) {
      return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте поисковую фразу."));
    }
    return Mono.fromSupplier(() -> providers.get(stores.require(store)))
        .flatMap(provider -> Mono.defer(() -> provider.find(query.strip()))
            .map(MarketplaceService::unique)
            .onErrorResume(error -> unavailable(provider, error)));
  }

  private static Mono<CatalogResult> unavailable(final CatalogProvider provider, final Throwable error) {
    final var pause = provider.pause();
    if (pause.isPresent()) {
      return Mono.just(new CatalogResult(List.of(), pause.get()));
    }
    log.warn("Каталог {} недоступен: {}", provider.store().label, error.getClass().getSimpleName());
    return Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Каталог временно недоступен."));
  }

  private static CatalogResult unique(final List<Listing> items) {
    final var results = new LinkedHashMap<String, Listing>();
    for (final var item : items) {
      results.putIfAbsent(item.url(), item);
      if (results.size() >= MAX_ITEMS) {
        break;
      }
    }
    return new CatalogResult(List.copyOf(results.values()), null);
  }
}
