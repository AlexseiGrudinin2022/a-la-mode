package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.contract.ai.model.Analysis;
import ru.lookbook.config.Limits;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.dto.PhotoRecipe.Step;
import ru.platform.Peer;

/** Проверяет ответ AI до применения команд к изображению. */
@Service
@RequiredArgsConstructor
class AnalysisClient implements AnalysisPort {
  private final Peer peer;

  @Override
  public Mono<List<Step>> analyze(
      final byte[] bytes, final Mode mode, final int width, final int height) {
    final var form = new MultipartBodyBuilder();
    form.part("mode", mode.name());
    form.part("file", bytes).filename("input");
    return peer.post("ai-service", "/internal/v1/analyses", 0, form.build(), Analysis.class)
        .map(
            result -> {
              if (!PhotoRecipe.MODEL_SET.equals(result.getModelSet())
                  || result.getVersion() != PhotoRecipe.VERSION
                  || result.getWidth() != width
                  || result.getHeight() != height
                  || result.getSteps().size() > Limits.BATCH_ITEMS) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "Разметка не соответствует изображению.");
              }
              return result.getSteps().stream()
                  .map(
                      c ->
                          new Step(
                              Action.valueOf(c.getAction()),
                              Kind.valueOf(c.getKind()),
                              Color.valueOf(c.getColor()),
                              c.getRegion(),
                              c.getMatte()))
                  .toList();
            })
        .onErrorMap(
            e -> !(e instanceof ResponseStatusException r && r.getStatusCode().is4xxClientError()),
            e ->
                new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Анализ фото временно недоступен. Повторите позже."));
  }
}
