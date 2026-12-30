package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.ai.api.SimilarityApi;
import ru.contract.ai.model.Scores;
import ru.contract.ai.model.TextBatch;
import ru.lookbook.service.TextSimilarityService;

/** Внутренний контракт сравнения поискового запроса и предложений. */
@RestController
@RequiredArgsConstructor
public class SimilarityController implements SimilarityApi {
  private final TextSimilarityService similarity;

  @Override
  public Mono<Scores> similarities(final Mono<TextBatch> batch, final ServerWebExchange exchange) {
    return batch.flatMap(b -> similarity.compare(b.getTexts())).map(v -> new Scores().values(v));
  }
}
