package ru.platform;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import reactor.core.publisher.Flux;

/** Автоконфигурация security-starter. */
@org.springframework.boot.autoconfigure.AutoConfigureOrder(
    org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity
@AutoConfiguration(
    before =
        org.springframework.boot.autoconfigure.security.reactive.ReactiveSecurityAutoConfiguration
            .class)
@ConditionalOnClass(ServerHttpSecurity.class)
@ConditionalOnProperty(name = "platform.security.enabled", matchIfMissing = true)
public class InternalSecurity {
  @Bean
  @ConditionalOnMissingBean
  ServiceTokens tokens(
      @Value("${spring.application.name}") final String app,
      @Value("${service.key}") final String secret) {
    return new ServiceTokens(app, secret);
  }

  private static ReactiveJwtAuthenticationConverter converter() {
    final var converter = new ReactiveJwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(
        jwt ->
            Flux.just(
                new SimpleGrantedAuthority("ROLE_" + jwt.getClaimAsString("role")),
                new SimpleGrantedAuthority("FROM_" + jwt.getClaimAsString("iss"))));
    return converter;
  }

  /** Внутренняя часть схемы шлюза доступна только при сборке общего OpenAPI самим шлюзом. */
  @Bean
  @Order(0)
  @ConditionalOnProperty(name = "platform.gateway", havingValue = "true")
  SecurityWebFilterChain gatewayDocumentation(final ServerHttpSecurity http, final ServiceTokens tokens) {
    return http.securityMatcher(ServerWebExchangeMatchers.pathMatchers("/gateway-schema"))
        .csrf(ServerHttpSecurity.CsrfSpec::disable)
        .authorizeExchange(a -> a.anyExchange().hasAuthority("FROM_api-gateway"))
        .oauth2ResourceServer(
            o -> o.jwt(j -> j.jwtDecoder(tokens.decoder()).jwtAuthenticationConverter(converter())))
        .build();
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnProperty(name = "platform.gateway", matchIfMissing = true, havingValue = "false")
  SecurityWebFilterChain inside(final ServerHttpSecurity http, final ServiceTokens tokens) {
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .authorizeExchange(
            a ->
                a.pathMatchers("/api/health")
                    .permitAll()
                    .pathMatchers("/api/admin/**")
                    .hasRole("ADMIN")
                    .pathMatchers("/api/**")
                    .hasAnyRole("VISITOR", "ADMIN")
                    .pathMatchers("/internal/v1/similarities", "/internal/v1/marketplace/search")
                    .hasAuthority("FROM_shopping-service")
                    .pathMatchers("/internal/v1/analyses")
                    .hasAuthority("FROM_media-service")
                    .pathMatchers("/internal/v1/events", "/internal/v1/reservations/**")
                    .hasAuthority("FROM_wardrobe-service")
                    .pathMatchers("/internal/v1/accounts/**")
                    .hasAuthority("FROM_api-gateway")
                    .pathMatchers(
                        "/internal/v1/images",
                        "/internal/v1/selected",
                        "/internal/v1/audience",
                        "/internal/v1/items")
                    .hasAuthority("FROM_outfit-service")
                    .pathMatchers("/internal/v1/configured")
                    .hasAuthority("FROM_outfit-service")
                    .pathMatchers("/internal/v1/normal")
                    .hasAnyAuthority("FROM_outfit-service", "FROM_wardrobe-service")
                    .pathMatchers("/internal/v1/settings")
                    .hasAnyAuthority("FROM_api-gateway", "FROM_auth-service",
                        "FROM_shopping-service", "FROM_wardrobe-service")
                    .pathMatchers("/v3/api-docs", "/v3/api-docs/**")
                    .hasAuthority("FROM_api-gateway")
                    .anyExchange()
                    .denyAll())
        .oauth2ResourceServer(
            o -> o.jwt(j -> j.jwtDecoder(tokens.decoder()).jwtAuthenticationConverter(converter())))
        .build();
  }
}
