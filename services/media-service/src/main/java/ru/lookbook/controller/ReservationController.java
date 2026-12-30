package ru.lookbook.controller;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.media.model.Receipt;
import ru.contract.media.model.Reservation;
import ru.lookbook.dto.Dto;
import ru.lookbook.service.PhotoViewService;
import ru.lookbook.service.ReservationService;
import ru.platform.Identity;

/** Внутренние операции сохранения и пакетного чтения. */
@RestController
@RequiredArgsConstructor
public class ReservationController implements ru.contract.media.api.MediaApi {
  private final ReservationService service;
  private final PhotoViewService views;

  @Override
  public Mono<Receipt> reserve(final Mono<Reservation> request, final ServerWebExchange exchange) {
    return Identity.ownerId()
        .flatMap(o -> request.flatMap(r -> service.reserve(o, r)))
        .map(id -> new Receipt().operation(id));
  }

  @PostMapping("/internal/v1/images")
  public Mono<List<byte[]>> images(@RequestBody final List<Dto.Item> items) {
    return Identity.ownerId().flatMap(o -> views.images(o, items));
  }
}
