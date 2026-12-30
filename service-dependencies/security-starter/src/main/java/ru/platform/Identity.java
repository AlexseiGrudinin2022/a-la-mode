package ru.platform;

import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import reactor.core.publisher.Mono;

/** Доверенные атрибуты только из проверенной подписи внутреннего запроса. */
public record Identity(long owner, String role, String caller) {
  public static Mono<Identity> current() {
    return ReactiveSecurityContextHolder.getContext()
        .map(c -> (Jwt) c.getAuthentication().getPrincipal())
        .map(
            j ->
                new Identity(
                    Long.parseLong(j.getSubject()),
                    j.getClaimAsString("role"),
                    j.getClaimAsString("iss")));
  }

  public static Mono<Long> ownerId() {
    return current().map(Identity::owner);
  }
}
