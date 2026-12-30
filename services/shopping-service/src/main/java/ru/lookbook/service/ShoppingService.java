package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Purchase;
import ru.lookbook.repository.PurchaseRepository;
import ru.platform.Peer;

/** Применяет общий каталог предложений к личному списку покупок. */
@Service
@RequiredArgsConstructor
public class ShoppingService {
  private final PurchaseRepository repository;
  private final ProductLinks links;
  private final Peer peer;

  private Mono<Dto.Settings> settings() {
    return peer.get("outfit-service", "/internal/v1/settings", 0, Dto.Settings.class);
  }

  private Dto.Purchase dto(Dto.Settings rules, Purchase p) {
    return new Dto.Purchase(p.id(), links.product(rules, p.product(), ""), p.bought());
  }

  public Mono<Dto.Product> product(String id) {
    return settings().map(s -> links.product(s, id, ""));
  }

  public Mono<List<Dto.Purchase>> list(long owner, boolean demo) {
    return settings().flatMap(s -> repository.list(owner, demo).map(p -> dto(s, p)).collectList());
  }

  public Mono<Dto.Purchase> put(long owner, Dto.Order order) {
    return settings()
        .flatMap(
            s -> {
              links.product(s, order.product(), "");
              return repository
                  .put(owner, order.product(), order.demo(), order.bought())
                  .map(p -> dto(s, p));
            });
  }

  public Mono<Void> delete(long owner, long id) {
    return repository.delete(owner, id);
  }
}
