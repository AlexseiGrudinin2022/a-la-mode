package ru.lookbook.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.Limits;

/** Нормализует логины и проверяет пароли с помощью BCrypt. */
@Service
class CredentialsService {
  private static final int BCRYPT_COST = 12;

  private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(BCRYPT_COST);
  private final String dummy = passwords.encode(UUID.randomUUID().toString());

  /** Проверяет длину пароля в символах и байтах UTF-8 перед хешированием. */
  String hash(final String secret) {
    if (secret.isBlank()
        || secret.length() < Limits.PASSWORD_MIN
        || secret.getBytes(StandardCharsets.UTF_8).length > Limits.PASSWORD_MAX_BYTES) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Пароль должен содержать от %d символов до %d байт."
              .formatted(Limits.PASSWORD_MIN, Limits.PASSWORD_MAX_BYTES));
    }
    return passwords.encode(secret);
  }

  /** Убирает внешние пробелы и приводит логин к нижнему регистру. */
  String normalize(final String login) {
    return login.strip().toLowerCase(Locale.ROOT);
  }

  /** Выполняет сравнение и для неизвестного пользователя с подставным хешем. */
  boolean matches(final String input, final String hash) {
    return input.getBytes(StandardCharsets.UTF_8).length <= Limits.PASSWORD_MAX_BYTES
        && passwords.matches(input, hash == null ? dummy : hash)
        && hash != null;
  }
}
