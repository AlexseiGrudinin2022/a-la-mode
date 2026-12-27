package ru.lookbook.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Dto;

/** Предоставляет текущего пользователя из контекста безопасности. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CurrentUser {

  /** Возвращает учётную запись авторизованного пользователя. */
  public static Dto.Account account() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getPrincipal() instanceof Dto.Account user ? user : null;
  }

  /** Возвращает идентификатор владельца для ограничения запросов. */
  public static long id() {
    var user = account();
    if (user == null) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Войдите в аккаунт.");
    }
    return user.id();
  }
}
