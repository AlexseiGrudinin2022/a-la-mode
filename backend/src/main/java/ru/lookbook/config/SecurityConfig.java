package ru.lookbook.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.service.AccountService;

/** Определяет доступ к API и восстанавливает личность пользователя из сессии. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {
  public static final String ADMIN_ONLY = "hasRole('ADMIN')";

  /** Задаёт открытые маршруты, вход, выход и правила доступа к управлению. */
  @Bean
  SecurityFilterChain access(
      HttpSecurity http,
      AccountService accounts,
      @Value("${server.servlet.session.cookie.name}") String cookieName)
      throws Exception {
    // В сессии хранится только идентификатор. Роль перечитывается при каждом запросе.
    var identity =
        new OncePerRequestFilter() {
          /** Перечитывает роль на каждом запросе, чтобы изменения прав действовали сразу. */
          @Override
          protected void doFilterInternal(
              HttpServletRequest request, HttpServletResponse response, FilterChain chain)
              throws ServletException, IOException {
            var session = request.getSession(false);
            if (session != null
                && session.getAttribute(AccountService.SESSION_KEY) instanceof Long id) {
              accounts
                  .find(id)
                  .ifPresent(
                      user ->
                          SecurityContextHolder.getContext()
                              .setAuthentication(
                                  UsernamePasswordAuthenticationToken.authenticated(
                                      user,
                                      null,
                                      List.of(new SimpleGrantedAuthority("ROLE_" + user.role())))));
            }
            chain.doFilter(request, response);
          }
        };
    return http.requestCache(c -> c.disable())
        .securityContext(c -> c.requireExplicitSave(true))
        .addFilterBefore(identity, AnonymousAuthenticationFilter.class)
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(ApiPaths.BASE + ApiPaths.HEALTH, ApiPaths.BASE + ApiPaths.SESSION)
                    .permitAll()
                    .requestMatchers(
                        ApiPaths.BASE + ApiPaths.LOGIN, ApiPaths.BASE + ApiPaths.REGISTER)
                    .anonymous()
                    .requestMatchers(ApiPaths.BASE + ApiPaths.ADMIN + "/**")
                    .hasRole(Role.ADMIN.name())
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (req, res, ex) -> res.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
                    .accessDeniedHandler(
                        (req, res, ex) -> res.setStatus(HttpServletResponse.SC_FORBIDDEN)))
        .logout(
            l ->
                l.logoutUrl(ApiPaths.BASE + ApiPaths.LOGOUT)
                    .deleteCookies(cookieName)
                    .logoutSuccessHandler(
                        (req, res, auth) -> res.setStatus(HttpServletResponse.SC_NO_CONTENT)))
        .build();
  }
}
