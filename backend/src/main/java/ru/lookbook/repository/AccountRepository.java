package ru.lookbook.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.lookbook.entity.Account;

/** Выполняет запросы к учётным записям. */
public interface AccountRepository extends JpaRepository<Account, Long> {
  /** Блокирует запись владельца на время изменения категорий. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from Account a where a.id=?1")
  Account lockCategories(long id);

  /** Ищет пользователя по нормализованному логину. */
  Optional<Account> findByLogin(String login);

  /** Возвращает учётные записи в порядке создания. */
  List<Account> findAllByOrderByIdAsc();
}
