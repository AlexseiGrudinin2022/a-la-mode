package ru.lookbook.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.platform.Peer;

/** Объединяет наружные маршруты. Внутренние схемы исключены настройками springdoc. */
@Service
@RequiredArgsConstructor
public class ContractService {
  private final Peer peer;
  private final ObjectMapper json;

  public Mono<JsonNode> merge(final java.util.Collection<String> services) {
    return Flux.fromIterable(services)
        .distinct()
        .flatMap(name -> peer.get(name + "-service", "/v3/api-docs", 0, ObjectNode.class), 2)
        .concatWith(peer.get("api-gateway", "/gateway-schema", 0, ObjectNode.class))
        .collectList()
        .map(
            docs -> {
              final var out = json.createObjectNode().put("openapi", "3.0.1");
              out.putObject("info").put("title", "À la Mode").put("version", "2.0");
              final var paths = out.putObject("paths");
              final var types = out.putObject("components").putObject("schemas");
              for (final var doc : docs) {
                doc.path("paths")
                    .fields()
                    .forEachRemaining(
                        e -> {
                          if (e.getKey().startsWith("/api/") && !e.getKey().contains("*")) {
                            paths.set(e.getKey(), e.getValue());
                          }
                        });
                doc.path("components")
                    .path("schemas")
                    .fields()
                    .forEachRemaining(e -> types.set(e.getKey(), e.getValue()));
              }
              return out;
            });
  }
}
