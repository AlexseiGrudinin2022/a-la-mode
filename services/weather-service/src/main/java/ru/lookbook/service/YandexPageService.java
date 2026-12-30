package ru.lookbook.service;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Service;

/** Извлекает наблюдение из страницы Яндекс Погоды через Jsoup при отсутствии ключа. */
@Service
class YandexPageService {
  static final String URL = "https://yandex.ru/pogoda/ru";
  private static final String CURRENT_TEMPERATURE =
      "[class*=AppFactTemperature_value], .fact__temp .temp__value";
  private static final String USER_AGENT = "A-la-Mode (personal wardrobe)";
  private static final int TIMEOUT_MS = 5500, MAX_BYTES = 3 * 1024 * 1024;

  private static final Pattern DEGREES = Pattern.compile("([+\\-−]?\\d{1,2})\\s*°(?:C)?");

  /** Запрашивает страницу для координат с ограничением времени и размера. */
  int read(double latitude, double longitude) throws IOException {
    var response =
        Jsoup.connect(URL + "?lat=" + latitude + "&lon=" + longitude)
            .userAgent(USER_AGENT)
            .header("Accept-Language", "ru")
            .timeout(TIMEOUT_MS)
            .followRedirects(false)
            .maxBodySize(MAX_BYTES)
            .execute();
    if (response.statusCode() != HttpURLConnection.HTTP_OK) {
      throw new IOException("Weather page unavailable");
    }
    return parse(response.parse());
  }

  /** Разбирает только текущую температуру и отклоняет страницу без показания. */
  static int parse(Document page) throws IOException {
    var fact = page.selectFirst(CURRENT_TEMPERATURE);
    if (fact != null) {
      var match = DEGREES.matcher(fact.text().strip());
      if (match.matches()) {
        return Integer.parseInt(match.group(1).replace('−', '-'));
      }
    }
    throw new IOException("No current observation on weather page");
  }
}
