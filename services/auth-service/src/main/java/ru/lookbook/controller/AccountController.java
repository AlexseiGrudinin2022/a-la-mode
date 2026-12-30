package ru.lookbook.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import ru.lookbook.config.ApiPaths;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model.Access;
import ru.lookbook.model.Model.Account;
import ru.lookbook.model.Model.Credentials;
import ru.lookbook.service.UserManagementService;
import ru.platform.Identity;

/** Принимает запросы входа, регистрации и управления пользователями. */
@RequiredArgsConstructor
@RestController
@RequestMapping(ApiPaths.BASE)
public class AccountController {
  private final UserManagementService users;
  private final ApiMapper mapper;

  @GetMapping(ApiPaths.USERS)
  public Mono<List<Account>> list() {
    return users.list().map(list -> list.stream().map(mapper::model).toList());
  }

  /** Создаёт посетителя по запросу администратора. */
  @PostMapping(ApiPaths.USERS)
  @ResponseStatus(HttpStatus.CREATED)
  public Mono<Account> create(@Valid @RequestBody Credentials input) {
    return users.create(mapper.input(input)).map(mapper::model);
  }

  /** Изменяет роль указанной учётной записи. */
  @PutMapping(ApiPaths.USERS + "/{id}/role")
  public Mono<Account> access(@PathVariable long id, @Valid @RequestBody Access input) {
    return Identity.ownerId().flatMap(o -> users.role(o, id, input.role())).map(mapper::model);
  }
}
