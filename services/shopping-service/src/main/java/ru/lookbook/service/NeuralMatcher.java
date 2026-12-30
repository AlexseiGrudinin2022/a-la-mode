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
  private static final Duration TIMEOUT = Duration.ofSeconds(4);
  private final PendingRequests<List<String>, List<Double>> pending = new PendingRequests<>();
  private final Peer peer;

  Mono<List<Double>> compare(final String query, final List<String> options) {
    if (options.size() < 2) {
      return Mono.just(List.of());
    }
    final var texts = Stream.concat(Stream.of(query), options.stream()).toList();
    return pending.share(texts, () -> request(texts));
  }

  private Mono<List<Double>> request(final List<String> texts) {
    final var batch = new TextBatch().texts(texts);
    return Mono.defer(() -> peer.post("ai-service", "/internal/v1/similarities", 0, batch, Scores.class))
        .timeout(TIMEOUT)
        .mapNotNull(Scores::getValues)
        .filter(
            scores ->
                scores.size() == texts.size() - 1
                    && scores.stream().allMatch(v -> v != null && Double.isFinite(v)))
        .doOnError(e -> log.warn("RuBERT недоступен: {}", e.getClass().getSimpleName()))
        .onErrorReturn(List.of())
        .defaultIfEmpty(List.of());
  }
}
