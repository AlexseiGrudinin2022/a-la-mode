package ru.lookbook.service;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

/** Проверенная ссылка на один артикул. Запрос и фрагмент исходной ссылки в магазин не передаются. */
record OzonProductLink(String sku, URI address) {
  private static final String ORIGIN = "https://www.ozon.ru";
  private static final String SKU = "[1-9][0-9]{0,18}";
  private static final Pattern PATH = Pattern.compile("/product/(?:[\\w-]+-)?(" + SKU + ")/?");

  /** Разрешает артикул, ссылку из разметки или полный адрес магазина. */
  static Optional<OzonProductLink> query(final String value) {
    return parse(value.matches(SKU) ? "/product/" + value + "/" : value);
  }

  static Optional<OzonProductLink> parse(final String value) {
    if (!value.startsWith("/product/") && !value.regionMatches(true, 0, "https://", 0, 8)) {
      return Optional.empty();
    }
    try {
      final URI uri = URI.create(value);
      final String host = uri.getRawAuthority();
      if (uri.isAbsolute() && !"www.ozon.ru".equalsIgnoreCase(host) && !"ozon.ru".equalsIgnoreCase(host)) {
        return Optional.empty();
      }
      final String path = uri.getRawPath();
      final var matcher = PATH.matcher(path);
      if (matcher.matches()) {
        final URI address = URI.create(ORIGIN + path + (path.endsWith("/") ? "" : "/"));
        return Optional.of(new OzonProductLink(matcher.group(1), address));
      }
    } catch (final IllegalArgumentException invalid) {
      return Optional.empty();
    }
    return Optional.empty();
  }

  String canonical() {
    return ORIGIN + "/product/" + sku + "/";
  }

  /** После перехода допускается только другой вариант написания ссылки на тот же товар. */
  boolean matches(final URI redirect) {
    return "www.ozon.ru".equals(redirect.getRawAuthority())
        && parse(redirect.toString()).map(OzonProductLink::sku).filter(sku::equals).isPresent();
  }
}
