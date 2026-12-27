package ru.lookbook.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Purchase;
import ru.lookbook.repository.PurchaseRepository;

/** Формирует предложения Ozon и ведёт список покупок владельца. */
@RequiredArgsConstructor
@Service
public class ShoppingService {
  private static final String OZON_SEARCH = "https://www.ozon.ru/search/?text=";

  private final ProductCatalogService catalog;
  private final SettingsService settings;
  private final PurchaseRepository repository;

  /** Составляет предложение с прямой и поисковой ссылками. */
  Dto.Product product(Dto.Settings rules, String key, String reason) {
    var entry = rules.offers().stream().filter(p -> p.id().equals(key)).findFirst().orElse(null);
    if (entry == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нет такого товара в каталоге.");
    }
    String query = URLEncoder.encode(entry.name(), StandardCharsets.UTF_8);
    return new Dto.Product(key, entry.name(), entry.url(), OZON_SEARCH + query, reason);
  }

  /** Проверяет, есть ли похожая вещь в гардеробе. */
  boolean owned(String key, List<Dto.Item> items) {
    var pattern = catalog.pattern(key);
    return items.stream()
        .anyMatch(
            i ->
                pattern.matcher(i.name().toLowerCase(Locale.ROOT)).find()
                    || i.kind().name().equalsIgnoreCase(key));
  }

  /** Преобразует сохранённую покупку в данные для выдачи. */
  private Dto.Purchase dto(Dto.Settings rules, Purchase p) {
    return new Dto.Purchase(p.getId(), product(rules, p.getProduct(), ""), p.isBought());
  }

  /** Возвращает покупки в выбранном режиме. */
  @Transactional(readOnly = true)
  public List<Dto.Purchase> list(boolean demo) {
    var rules = settings.current();
    return repository.findByOwnerIdAndDemoOrderByIdDesc(CurrentUser.id(), demo).stream()
        .map(p -> dto(rules, p))
        .toList();
  }

  /** Добавляет товар или меняет состояние существующей покупки. */
  @Transactional
  public Dto.Purchase put(Dto.Order order) {
    var rules = settings.current();
    product(rules, order.product(), "");
    var p =
        repository
            .findByOwnerIdAndProductAndDemo(CurrentUser.id(), order.product(), order.demo())
            .orElseGet(Purchase::new);
    p.setOwnerId(CurrentUser.id());
    p.setProduct(order.product());
    p.setDemo(order.demo());
    p.setBought(order.bought());
    return dto(rules, repository.save(p));
  }

  /** Удаляет только покупку текущего пользователя. */
  @Transactional
  public void delete(long id) {
    repository.deleteByIdAndOwnerId(id, CurrentUser.id());
  }
}
