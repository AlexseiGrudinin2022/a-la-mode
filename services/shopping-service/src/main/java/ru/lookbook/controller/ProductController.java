package ru.lookbook.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.contract.shopping.model.Product;
import ru.lookbook.service.ShoppingService;

/** Внутреннее представление товарной ссылки. */
@RestController
@RequiredArgsConstructor
public class ProductController implements ru.contract.shopping.api.ShoppingApi {
  private final ShoppingService shopping;
  private final com.fasterxml.jackson.databind.ObjectMapper mapper;

  @Override
  public Mono<Product> product(final String id, final ServerWebExchange exchange) {
    return shopping.product(id).map(value -> mapper.convertValue(value, Product.class));
  }
}
