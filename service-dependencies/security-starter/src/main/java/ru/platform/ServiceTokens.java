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

  NimbusReactiveJwtDecoder decoder() {
    final var decoder = NimbusReactiveJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefault(),
            jwt ->
                jwt.getAudience().contains(app)
                        && jwt.getClaimAsString("iss").matches("api-gateway|[a-z]+-service")
                        && jwt.getExpiresAt() != null
                        && jwt.getExpiresAt().isAfter(Instant.now())
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
    return decoder;
  }
}
