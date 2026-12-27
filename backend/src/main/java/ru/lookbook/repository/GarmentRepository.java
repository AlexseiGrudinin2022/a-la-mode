package ru.lookbook.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.lookbook.entity.Garment;

/** Выбирает вещи в границах гардероба владельца. */
public interface GarmentRepository extends JpaRepository<Garment, Long> {
  /** Возвращает вещи от новых к старым. */
  Page<Garment> findByOwnerIdAndDemoOrderByIdDesc(long ownerId, boolean demo, Pageable page);

  /** Выбирает вещи в порядке добавления для воспроизводимого подбора. */
  List<Garment> findByOwnerIdAndDemoOrderByIdAsc(long ownerId, boolean demo);

  /** Сбрасывает привязки к изменённым общим категориям. */
  @Modifying
  @Query(
      "update Garment g set g.categoryId=null where g.categoryId in ?1 and g.ownerId in (select"
          + " a.id from Account a where a.categoryJson is null)")
  void resetCategories(List<String> deleted);

  /** Сбрасывает привязки к личным категориям владельца. */
  @Modifying
  @Query("update Garment g set g.categoryId=null where g.ownerId=?1 and g.categoryId in ?2")
  void resetPersonal(long ownerId, List<String> deleted);

  /** Проверяет наличие вещей в выбранном режиме. */
  boolean existsByOwnerIdAndDemo(long ownerId, boolean demo);

  /** Ищет вещь с проверкой владельца. */
  Optional<Garment> findByIdAndOwnerId(long id, long ownerId);

  /** Выбирает принадлежащие владельцу вещи из набора идентификаторов. */
  List<Garment> findByIdInAndOwnerId(List<Long> ids, long ownerId);
}
