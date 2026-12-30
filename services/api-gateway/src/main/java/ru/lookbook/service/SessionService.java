package ru.lookbook.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.platform.Peer;

/** Хранит только идентификатор. Права перечитываются при каждом запросе. */
@Service
@RequiredArgsConstructor
public class SessionService {
  private static final String ACCOUNT = "account";
  private static final String AUTH = "auth-service", PATH = "/internal/v1/accounts/";
  private final Peer peer;

  public Mono<Dto.Account> current(final WebSession session) {
    final Long id = session.getAttribute(ACCOUNT);
    return id == null ? Mono.empty() : peer.get(AUTH, PATH + id, id, Dto.Account.class);
  }

  public Mono<Dto.Account> enter(
      final WebSession session, final Dto.Credentials input, final boolean signup) {
    return peer.post(AUTH, PATH + (signup ? "register" : "login"), 0, input, Dto.Account.class)
        .flatMap(
            a ->
                session
                    .changeSessionId()
                    .then(
                        Mono.fromSupplier(
                            () -> {
                              session.getAttributes().put(ACCOUNT, a.id());
                              return a;
                            })));
  }

  public Mono<Dto.Session> state(final String csrf, final java.security.Principal principal) {
    final var account =
        principal instanceof Authentication auth ? (Dto.Account) auth.getPrincipal() : null;
    return peer.get("outfit-service", "/internal/v1/settings", 0, Dto.Settings.class)
        .map(Dto.Settings::registration)
        .onErrorReturn(false)
        .map(open -> new Dto.Session(account, csrf, open));
  }
}
