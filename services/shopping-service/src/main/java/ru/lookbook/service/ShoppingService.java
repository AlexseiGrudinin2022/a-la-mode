package ru.lookbook.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Air;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Purchase;
import ru.lookbook.repository.PurchaseRepository;
import ru.platform.Peer;

/** Применяет настройки поиска к личному списку покупок. */
@Service
@RequiredArgsConstructor
public class ShoppingService {
  private final PurchaseRepository repository;
  private final ProductLinks links;
  private final Peer peer;

  Mono<Dto.Settings> settings() {
    return peer.get("outfit-service", "/internal/v1/settings", 0, Dto.Settings.class);
  }

  private Dto.Purchase dto(final Dto.Settings rules, final Purchase p) {
    return new Dto.Purchase(
        p.id(),
        links.product(
            rules,
            p.product(),
            "",
            p.style().isEmpty() ? null : Style.valueOf(p.style()),
            p.air().isEmpty() ? null : Air.valueOf(p.air())),
        p.bought());
  }

  public Mono<Dto.Product> product(final String id) {
    return settings().map(s -> links.product(s, id, "", null, null));
  }

  public Flux<Dto.Purchase> list(final long owner, final boolean demo) {
    return settings().flatMapMany(s -> repository.list(owner, demo).map(p -> dto(s, p)));
  }

  public Mono<Dto.Purchase> put(final long owner, final Dto.Order order) {
    return settings()
        .flatMap(
            s -> {
              links.offer(s, order.product());
              return repository
                  .put(
                      owner,
                      order.product(),
                      order.demo(),
                      order.bought(),
                      order.style() == null ? "" : order.style().name(),
                      order.air() == null ? "" : order.air().name())
                  .map(p -> dto(s, p));
            });
  }

  public Mono<Void> delete(final long owner, final long id) {
    return repository.delete(owner, id);
  }
}
