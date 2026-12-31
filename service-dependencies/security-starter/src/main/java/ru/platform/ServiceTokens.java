package ru.platform;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;

/** Короткий пропуск в конкретный сервис. В браузер и логи не передаётся. */
public final class ServiceTokens {
  private final String app;
  private final NimbusJwtEncoder encoder;
  private final SecretKeySpec key;

  public ServiceTokens(final String app, final String secret) {
    this.app = app;
    key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  public String issue(final String target, final long owner, final String role) {
    final var time = Instant.now();
    final var claims =
        JwtClaimsSet.builder()
            .issuer(app)
            .audience(List.of(target))
            .issuedAt(time)
            .expiresAt(time.plusSeconds(45))
            .subject(Long.toString(owner))
            .claim("role", role)
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  /** Пользовательскую роль передаёт только шлюз после проверки сессии. */
  private static boolean allowedIdentity(final Jwt jwt) {
    final String issuer = jwt.getClaimAsString("iss");
    final String role = jwt.getClaimAsString("role");
    final String subject = jwt.getSubject();
    if (issuer == null || subject == null || !subject.matches("0|[1-9][0-9]{0,18}")) {
      return false;
    }
    if ("SERVICE".equals(role)) {
      return "api-gateway".equals(issuer) || issuer.matches("[a-z]+-service");
    }
    return "api-gateway".equals(issuer) && !"0".equals(subject)
        && ("ADMIN".equals(role) || "VISITOR".equals(role));
  }

  NimbusReactiveJwtDecoder decoder() {
    final var decoder = NimbusReactiveJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefault(),
            jwt ->
                jwt.getAudience() != null
                        && jwt.getAudience().contains(app)
                        && allowedIdentity(jwt)
                        && jwt.getExpiresAt() != null
                        && jwt.getExpiresAt().isAfter(Instant.now())
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
    return decoder;
  }
}
