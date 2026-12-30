package ru.platform;

import java.time.Duration;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/** Обращения только к известным узлам внутренней сети, без переноса пользовательских заголовков. */
@RequiredArgsConstructor
public final class Peer {
  private final WebClient client;
  private final ServiceTokens tokens;
  private final int port;
  private final Duration requestTimeout;

  public WebClient.RequestBodySpec request(
      final String service,
      final HttpMethod method,
      final String path,
      final long owner,
      final String role) {
    return client
        .method(method)
        .uri(java.net.URI.create("http://" + service + ":" + port + path))
        .headers(h -> h.setBearerAuth(tokens.issue(service, owner, role)));
  }

  public <T> Mono<T> get(
      final String service, final String path, final long owner, final Class<T> type) {
    return read(request(service, HttpMethod.GET, path, owner, "SERVICE"), type);
  }

  public <T> Mono<T> post(
      final String service,
      final String path,
      final long owner,
      final Object input,
      final Class<T> type) {
    return read(request(service, HttpMethod.POST, path, owner, "SERVICE").bodyValue(input), type);
  }

  public <T> Mono<T> read(final WebClient.RequestHeadersSpec<?> request, final Class<T> type) {
    return request
        .retrieve()
        .bodyToMono(type)
        .timeout(requestTimeout)
        .onErrorMap(
            WebClientResponseException.class,
            e -> {
              final var problem =
                  e.getHeaders().getContentType() != null
                          && org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON
                              .isCompatibleWith(e.getHeaders().getContentType())
                      ? e.getResponseBodyAs(ProblemDetail.class)
                      : null;
              return new ResponseStatusException(
                  e.getStatusCode(),
                  problem == null ? "Сервис отклонил запрос." : problem.getDetail());
            })
        .onErrorMap(
            e -> e instanceof TimeoutException || e instanceof WebClientRequestException,
            e ->
                new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Сервис временно недоступен."));
  }
}
