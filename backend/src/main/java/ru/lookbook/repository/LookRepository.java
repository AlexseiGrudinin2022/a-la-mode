package ru.lookbook.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.lookbook.entity.Look;

/** Ограничивает выборки сохранённых образов владельцем. */
public interface LookRepository extends JpaRepository<Look, Long> {
  /** Возвращает образы от новых к старым. */
  List<Look> findByOwnerIdAndDemoOrderByIdDesc(long ownerId, boolean demo);

  /** Удаляет образ по идентификатору и владельцу. */
  long deleteByIdAndOwnerId(long id, long ownerId);

  /** Находит образы, содержащие заданную вещь. */
  @Query("select l from Look l where l.ownerId = :owner and :item member of l.items")
  List<Look> containing(@Param("owner") long owner, @Param("item") Long item);
}
