package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.platform.Peer;

/** Пакетное получение состава без фото. Для коллажа запрашиваются только выбранные вещи. */
@Service
@RequiredArgsConstructor
class WardrobeClient {
  private final Peer peer;

  Mono<List<Dto.Item>> all(final long owner, final boolean demo) {
    return peer.get("wardrobe-service", "/internal/v1/items?demo=" + demo, owner, Dto.Page.class)
        .map(Dto.Page::items);
  }

  Mono<List<Dto.Item>> selected(final long owner, final List<Long> ids) {
    return peer.post("wardrobe-service", "/internal/v1/selected", owner, ids, Dto.Item[].class)
        .map(java.util.Arrays::asList);
  }
}
