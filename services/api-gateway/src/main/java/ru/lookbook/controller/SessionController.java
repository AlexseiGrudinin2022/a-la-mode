package ru.lookbook.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;
import ru.lookbook.mapper.ApiMapper;
import ru.lookbook.model.Model;
import ru.lookbook.service.SessionService;

/** Внешние операции с пользовательской сессией. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class SessionController {
  private final SessionService sessions;
  private final ApiMapper mapper;

  @GetMapping("/session")
  public Mono<Model.Session> session(final ServerWebExchange exchange) {
    return exchange
        .<Mono<CsrfToken>>getRequiredAttribute(CsrfToken.class.getName())
        .flatMap(
            t ->
                exchange
                    .getPrincipal()
                    .map(java.util.Optional::of)
                    .defaultIfEmpty(java.util.Optional.empty())
                    .flatMap(p -> sessions.state(t.getToken(), p.orElse(null))))
        .map(mapper::model);
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public Mono<Model.Account> register(
      @Valid @RequestBody final Model.Credentials input, final WebSession session) {
    return sessions.enter(session, mapper.input(input), true).map(mapper::model);
  }

  @PostMapping("/login")
  public Mono<Model.Account> login(
      @Valid @RequestBody final Model.Credentials input, final WebSession session) {
    return sessions.enter(session, mapper.input(input), false).map(mapper::model);
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public Mono<Void> logout(final WebSession session) {
    return session.invalidate();
  }
}
