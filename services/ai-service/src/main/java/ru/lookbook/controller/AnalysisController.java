package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.codec.multipart.Part;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.contract.ai.api.AiApi;
import ru.contract.ai.model.Analysis;
import ru.lookbook.service.AnalysisQueue;
import ru.platform.Uploads;

/** Принимает один кадр и возвращает только команды сегментации. */
@RestController
@RequiredArgsConstructor
public class AnalysisController implements AiApi {
  private final AnalysisQueue queue;

  @Override
  public Mono<Analysis> analyse(
      final Flux<Part> file, final String mode, final ServerWebExchange exchange) {
    return file.single().flatMap(Uploads::bytes).flatMap(bytes -> queue.run(bytes, mode));
  }
}
