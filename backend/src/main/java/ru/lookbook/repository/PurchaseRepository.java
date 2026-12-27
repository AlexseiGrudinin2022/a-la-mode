package ru.lookbook.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.lookbook.entity.Purchase;

/** Выполняет запросы к покупкам конкретного пользователя. */
public interface PurchaseRepository extends JpaRepository<Purchase, Long> {
  /** Выбирает покупки от новых к старым. */
  List<Purchase> findByOwnerIdAndDemoOrderByIdDesc(long ownerId, boolean demo);

  /** Удаляет запись при совпадении владельца. */
  long deleteByIdAndOwnerId(long id, long ownerId);

  /** Ищет товар в личном или демонстрационном списке владельца. */
  Optional<Purchase> findByOwnerIdAndProductAndDemo(long ownerId, String product, boolean demo);
}
