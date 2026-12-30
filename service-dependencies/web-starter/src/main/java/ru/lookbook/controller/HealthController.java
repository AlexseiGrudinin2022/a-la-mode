package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.lookbook.config.ApiPaths;

/** Передаёт состояние готовности Spring Boot проверке контейнера. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class HealthController {
  private final ApplicationAvailability availability;

  /**
   * Разрешает запуск Nginx после завершения миграции снимков и подготовки демонстрационного набора.
   */
  @GetMapping(ApiPaths.HEALTH)
  public ResponseEntity<Void> health() {
    return ResponseEntity.status(
            availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE)
        .build();
  }
}
