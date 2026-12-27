package ru.lookbook.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Общая часть адресов API и маршруты, по которым Spring Security проверяет доступ. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ApiPaths {
  public static final String BASE = "/api/v1";
  public static final String HEALTH = "/health";
  public static final String SESSION = "/auth/session";
  public static final String LOGIN = "/auth/login";
  public static final String REGISTER = "/auth/register";
  public static final String LOGOUT = "/auth/logout";
  public static final String ADMIN = "/admin";
  public static final String USERS = ADMIN + "/users";
}
