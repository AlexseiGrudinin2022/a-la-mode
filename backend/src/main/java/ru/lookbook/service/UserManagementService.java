package ru.lookbook.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.config.Limits;
import ru.lookbook.config.SecurityConfig;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Account;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.repository.AccountRepository;

/** Управляет созданием посетителей и назначением ролей. */
@RequiredArgsConstructor
@Service
@Transactional
public class UserManagementService {
  private static final Pattern NAME =
      Pattern.compile("[a-zа-яё0-9._-]{%d,%d}".formatted(Limits.LOGIN_MIN, Limits.LOGIN_MAX));
  private final AccountRepository accounts;
  private final DemoService demo;
  private final ApiMapper mapper;
  private final CredentialsService credentials;

  /** Создаёт учётную запись по запросу администратора. */
  @PreAuthorize(SecurityConfig.ADMIN_ONLY)
  public Dto.Account create(Dto.Credentials input) {
    return createVisitor(input);
  }

  /** Проверяет уникальность логина и создаёт посетителя с демонстрационными вещами. */
  Dto.Account createVisitor(Dto.Credentials input) {
    var login = credentials.normalize(input.login());
    if (!NAME.matcher(login).matches()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Логин от %d до %d символов. Используйте буквы, цифры, точку, дефис или подчёркивание."
              .formatted(Limits.LOGIN_MIN, Limits.LOGIN_MAX));
    }
    var acc = new Account();
    acc.setLogin(login);
    acc.setPasswordHash(credentials.hash(input.password()));
    acc.setRole(Role.VISITOR);
    try {
      accounts.saveAndFlush(acc);
    } catch (DataIntegrityViolationException conflict) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Этот логин уже занят.");
    }
    try {
      demo.seed(acc.getId());
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
    return mapper.account(acc);
  }

  /** Возвращает администратору список пользователей без хешей паролей. */
  @PreAuthorize(SecurityConfig.ADMIN_ONLY)
  @Transactional(readOnly = true)
  public List<Dto.Account> list() {
    return accounts.findAllByOrderByIdAsc().stream().map(mapper::account).toList();
  }

  /** Изменяет роль с защитой исходного администратора и собственной записи. */
  @PreAuthorize(SecurityConfig.ADMIN_ONLY)
  public Dto.Account role(long id, Role role) {
    if (id == CurrentUser.id() || id == AccountService.ADMIN_ID) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Нельзя менять свою роль или роль основного администратора.");
    }
    var acc =
        accounts
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден."));
    acc.setRole(role);
    return mapper.account(acc);
  }
}
