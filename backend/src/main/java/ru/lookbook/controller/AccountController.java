package ru.lookbook.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Access;
import ru.lookbook.model.Model.Account;
import ru.lookbook.model.Model.Credentials;
import ru.lookbook.model.Model.Session;
import ru.lookbook.service.AccountService;
import ru.lookbook.service.UserManagementService;

/** Принимает запросы входа, регистрации и управления пользователями. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class AccountController {
  private final AccountService service;
  private final UserManagementService users;
  private final ApiMapper mapper;

  /** Возвращает данные сессии и токен защиты запросов от подделки. */
  @GetMapping(ApiPaths.SESSION)
  public Session session(CsrfToken csrf) {
    return mapper.model(service.session(csrf.getToken()));
  }

  /** Открывает сессию по логину и паролю. */
  @PostMapping(ApiPaths.LOGIN)
  public Account login(@Valid @RequestBody Credentials input, HttpServletRequest request) {
    return mapper.model(service.login(mapper.input(input), request));
  }

  /** Регистрирует посетителя и открывает его сессию. */
  @PostMapping(ApiPaths.REGISTER)
  @ResponseStatus(HttpStatus.CREATED)
  public Account register(@Valid @RequestBody Credentials input, HttpServletRequest request) {
    return mapper.model(service.register(mapper.input(input), request));
  }

  /** Отдаёт администратору список учётных записей без паролей. */
  @GetMapping(ApiPaths.USERS)
  public List<Account> list() {
    return users.list().stream().map(mapper::model).toList();
  }

  /** Создаёт посетителя по запросу администратора. */
  @PostMapping(ApiPaths.USERS)
  @ResponseStatus(HttpStatus.CREATED)
  public Account create(@Valid @RequestBody Credentials input) {
    return mapper.model(users.create(mapper.input(input)));
  }

  /** Изменяет роль указанной учётной записи. */
  @PutMapping(ApiPaths.USERS + "/{id}/role")
  public Account access(@PathVariable long id, @Valid @RequestBody Access input) {
    return mapper.model(users.role(id, input.role()));
  }
}
