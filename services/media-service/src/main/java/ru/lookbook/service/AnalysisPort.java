package ru.lookbook.service;

import java.util.List;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.PhotoRecipe;

/** Разметка оригинала при отсутствии подходящего сценария. */
interface AnalysisPort {
  Mono<List<PhotoRecipe.Step>> analyze(byte[] bytes, PhotoRecipe.Mode mode, int width, int height);
}
