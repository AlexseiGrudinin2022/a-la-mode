package ru.lookbook.service;

import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ru.lookbook.dto.Dto.Listing;

/** Общие ограничения на валюту, цену, остаток и рейтинг товаров. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ListingValidator {
  static final String RUB = "RUB";
  static final Pattern POSITIVE_COUNT = Pattern.compile("[1-9][0-9]*");
  private static final int MAX_TITLE_LENGTH = 300;
  private static final Pattern PRICE = Pattern.compile("[0-9]{1,10}(?:\\.[0-9]{1,2})?");

  static Optional<Listing> listing(
      final String title, final Optional<String> link, final String price, final String stars) {
    if (title.isBlank() || title.length() > MAX_TITLE_LENGTH || !PRICE.matcher(price).matches()) {
      return Optional.empty();
    }
    try {
      if (link.isEmpty()) {
        return Optional.empty();
      }
      final double cost = Double.parseDouble(price);
      final Double rating = stars.isBlank() ? null : Double.valueOf(stars.replace(',', '.'));
      if (cost > 0
          && cost <= Integer.MAX_VALUE
          && (rating == null || Double.isFinite(rating) && rating >= 0 && rating <= 5)) {
        final String url = link.get();
        return Optional.of(new Listing(title.strip(), url, (int) Math.ceil(cost), rating));
      }
    } catch (final IllegalArgumentException ex) {
      return Optional.empty();
    }
    return Optional.empty();
  }
}
