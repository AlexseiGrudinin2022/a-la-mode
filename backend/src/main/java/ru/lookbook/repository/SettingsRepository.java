package ru.lookbook.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.lookbook.entity.AppSettings;

/** Управляет блокировками при изменении общих настроек и назначении категорий. */
public interface SettingsRepository extends JpaRepository<AppSettings, Integer> {
  /** Получает запись для согласованного изменения настроек. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from AppSettings s where s.id=1")
  AppSettings forUpdate();

  /** Защищает действующую редакцию на время назначения категории. */
  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select s from AppSettings s where s.id=1")
  AppSettings forAssignment();
}
