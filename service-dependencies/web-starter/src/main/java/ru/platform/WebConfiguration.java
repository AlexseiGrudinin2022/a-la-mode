package ru.platform;

import io.netty.channel.ChannelOption;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/** Автоконфигурация web-starter. */
@AutoConfiguration
@EnableConfigurationProperties(PeerSettings.class)
@ConditionalOnClass(WebClient.class)
@ConditionalOnProperty(name = "platform.web.enabled", matchIfMissing = true)
public class WebConfiguration {
  @Bean
  @ConditionalOnMissingBean
  Peer peer(
      final WebClient.Builder builder,
      final ServiceTokens tokens,
      final PeerSettings settings,
      @Value("${server.port:8080}") final int port) {
    final var http =
        HttpClient.create()
            // Docker может сразу отдать освободившийся IP другому контейнеру.
            .resolver(
                dns ->
                    dns.cacheMaxTimeToLive(settings.getDnsTtl())
                        .cacheNegativeTimeToLive(Duration.ZERO))
            .option(
                ChannelOption.CONNECT_TIMEOUT_MILLIS,
                Math.toIntExact(settings.getConnectTimeout().toMillis()))
            .responseTimeout(settings.getResponseTimeout());
    return new Peer(
        builder
            .clientConnector(new ReactorClientHttpConnector(http))
            .codecs(
                c ->
                    c.defaultCodecs()
                        .maxInMemorySize(Math.toIntExact(settings.getMaxResponse().toBytes())))
            .build(),
        tokens,
        port,
        settings.getRequestTimeout());
  }

  @Bean
  @ConditionalOnMissingBean
  Json json(final com.fasterxml.jackson.databind.ObjectMapper mapper) {
    return new Json(mapper);
  }
}
