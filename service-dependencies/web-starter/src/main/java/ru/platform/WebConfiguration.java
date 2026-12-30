package ru.platform;

import io.netty.channel.ChannelOption;
import java.time.Duration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/** Автоконфигурация web-starter. */
@AutoConfiguration
@ConditionalOnClass(WebClient.class)
@ConditionalOnProperty(name = "platform.web.enabled", matchIfMissing = true)
public class WebConfiguration {
  @Bean
  @ConditionalOnMissingBean
  Peer peer(WebClient.Builder builder, ServiceTokens tokens) {
    var http =
        HttpClient.create()
            // Docker может сразу отдать освободившийся IP другому контейнеру.
            .resolver(
                dns ->
                    dns.cacheMaxTimeToLive(Duration.ofSeconds(1))
                        .cacheNegativeTimeToLive(Duration.ZERO))
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 2500)
            .responseTimeout(Duration.ofSeconds(80));
    return new Peer(
        builder
            .clientConnector(new ReactorClientHttpConnector(http))
            .codecs(c -> c.defaultCodecs().maxInMemorySize(40 * 1024 * 1024))
            .build(),
        tokens);
  }

  @Bean
  @ConditionalOnMissingBean
  Json json(com.fasterxml.jackson.databind.ObjectMapper mapper) {
    return new Json(mapper);
  }
}
