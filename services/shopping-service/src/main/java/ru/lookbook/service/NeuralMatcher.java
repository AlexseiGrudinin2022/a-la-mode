package ru.lookbook.service;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.contract.ai.model.Scores;
import ru.contract.ai.model.TextBatch;
import ru.platform.Peer;

/** Передаёт локальной модели только поисковые фразы и общедоступные названия. */
@Service
@Slf4j
@RequiredArgsConstructor
class NeuralMatcher {
  private final Peer peer;

  Mono<List<Double>> compare(final String query, final List<String> options) {
    if (options.isEmpty()) {
      return Mono.just(List.of());
    }
    final var batch =
        new TextBatch().texts(Stream.concat(Stream.of(query), options.stream()).toList());
    return peer.post("ai-service", "/internal/v1/similarities", 0, batch, Scores.class)
        .timeout(Duration.ofSeconds(4))
        .map(Scores::getValues)
        .filter(
            scores ->
                scores.size() == options.size()
                    && scores.stream().allMatch(v -> v != null && Double.isFinite(v)))
        .doOnError(e -> log.warn("RuBERT недоступен: {}", e.getClass().getSimpleName()))
        .onErrorReturn(List.of())
        .defaultIfEmpty(List.of());
  }
}
