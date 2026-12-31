package ru.lookbook.repository;

import org.springframework.data.repository.Repository;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.AppSettings;

/** Spring Data сравнивает и увеличивает ревизию при записи настроек. */
public interface SettingsRepository extends Repository<AppSettings, Integer> {
  Mono<AppSettings> findById(Integer id);

  Mono<AppSettings> save(AppSettings settings);
}
