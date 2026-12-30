package ru.lookbook.controller;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.service.ContractService;
import ru.platform.Peer;

/** Разрешает только внешние маршруты. Тело потоком проходит к адресату без перекодирования. */
@RestController
@RequiredArgsConstructor
public class RoutingController {
  private final Peer peer;
  private final ContractService schema;
  private static final Map<String, String> ROUTES =
      Map.ofEntries(
          Map.entry("admin/users", "auth"),
          Map.entry("admin/settings", "outfit"),
          Map.entry("config", "wardrobe"),
          Map.entry("categories", "wardrobe"),
          Map.entry("items", "wardrobe"),
          Map.entry("photos", "media"),
          Map.entry("previews", "media"),
          Map.entry("suggestions", "outfit"),
          Map.entry("looks", "outfit"),
          Map.entry("collages", "outfit"),
          Map.entry("purchases", "shopping"),
          Map.entry("weather", "weather"),
          Map.entry("connection", "weather"));

  @GetMapping("/api/openapi")
  public Mono<JsonNode> openapi() {
    return schema.merge(ROUTES.values());
  }

  @RequestMapping("/api/**")
  public Mono<Void> forward(final ServerWebExchange exchange, final Authentication auth) {
    final var input = exchange.getRequest();
    final var uri = input.getURI();
    final var path = uri.getRawPath();
    if (!path.matches("/api/[a-zA-Z0-9/-]+")) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    final var name =
        ROUTES.entrySet().stream()
            .filter(
                e ->
                    path.equals("/api/" + e.getKey())
                        || path.startsWith("/api/" + e.getKey() + "/"))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    final Dto.Account user = (Dto.Account) auth.getPrincipal();
    final var request =
        peer.request(
            name + "-service",
            input.getMethod(),
            path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()),
            user.id(),
            user.role().name());
    final var type = input.getHeaders().getContentType();
    if (type != null) {
      request.contentType(type);
    }
    final var output = exchange.getResponse();
    return request
        .body(BodyInserters.fromDataBuffers(input.getBody()))
        .exchangeToMono(
            response -> {
              output.setStatusCode(response.statusCode());
              response.headers().contentType().ifPresent(output.getHeaders()::setContentType);
              output.getHeaders().setCacheControl("no-store");
              return output.writeWith(response.bodyToFlux(DataBuffer.class));
            })
        .onErrorMap(
            WebClientRequestException.class,
            e ->
                new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Сервис временно недоступен."));
  }
}
