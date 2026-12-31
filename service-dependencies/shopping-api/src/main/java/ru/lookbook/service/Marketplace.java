package ru.lookbook.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;

/** Разрешённые магазины и их публичные ссылки. Адрес нельзя передать в параметрах запроса. */
@RequiredArgsConstructor
public enum Marketplace {
  OZON("ozon", "Ozon", "https://www.ozon.ru/search/?text="),
  WILDBERRIES("wildberries", "Wildberries", "https://www.wildberries.ru/catalog/0/search.aspx?search="),
  YANDEX_MARKET("yandex-market", "Яндекс Маркет", "https://market.yandex.ru/search?text=");

  public final String id;
  public final String label;
  private final String searchPrefix;

  /** Передаёт магазину только закодированную фразу. */
  public String searchUrl(final String query) {
    return searchPrefix + URLEncoder.encode(query, StandardCharsets.UTF_8);
  }

  boolean matches(final String value) {
    return id.equalsIgnoreCase(value) || label.equalsIgnoreCase(value);
  }
}
