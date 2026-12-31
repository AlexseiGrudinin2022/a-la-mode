package ru.lookbook.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.context.ServerSecurityContextRepository;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.lookbook.service.SessionService;

/** Проверяет CSRF для изменения данных и восстанавливает роль из сервиса пользователей. */
@Configuration
public class BrowserSecurity {
  @Bean
  SecurityWebFilterChain browser(final ServerHttpSecurity http, final SessionService sessions) {
    return http.securityContextRepository(
            new ServerSecurityContextRepository() {
              @Override
              public Mono<Void> save(
                  final ServerWebExchange exchange, final SecurityContext context) {
                return Mono.empty();
              }

              @Override
              public Mono<SecurityContext> load(final ServerWebExchange exchange) {
                return exchange
                    .getSession()
                    .flatMap(sessions::current)
                    .map(
                        a ->
                            new SecurityContextImpl(
                                UsernamePasswordAuthenticationToken.authenticated(
                                    a,
                                    null,
                                    List.of(new SimpleGrantedAuthority("ROLE_" + a.role())))));
              }
            })
        .csrf(c -> c.csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler()))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
        .authorizeExchange(
            a ->
                a.pathMatchers("/api/auth/session", "/api/auth/login", "/api/auth/register",
                        "/api/auth/logout", "/api/health")
                    .permitAll()
                    .pathMatchers("/api/admin/**", "/api/openapi", "/api/openapi/**")
                    .hasRole("ADMIN")
                    .pathMatchers("/api/**")
                    .authenticated()
                    .anyExchange()
                    .denyAll())
        .build();
  }
}
