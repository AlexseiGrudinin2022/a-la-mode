package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Dto.Listing;

/** Проверяет отбор по названиям и остаткам без сетевых обращений. */
class YmlCatalogServiceTest {
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-02T00:00:00Z"), ZoneOffset.UTC);
  private final YmlCatalogService catalog =
      new YmlCatalogService(new OzonProperties(), new OzonDecoder(new ObjectMapper()), CLOCK);

  @Test
  void rejectsUnknownStockAndNestedFieldsButAllowsMissingOptionalCount() {
    final String xml = feed("""
        <offer available="true"><name>Шарф</name><url>/product/1/</url>
          <price>300</price><currencyId>RUB</currencyId><count/></offer>
        <offer available="true"><name>Шарф</name><url>/product/2/</url>
          <price>100</price><currencyId>RUB</currencyId><count>нет</count></offer>
        <offer available="true"><name>Шарф</name><url>/product/3/</url>
          <details><price>100</price><currencyId>RUB</currencyId></details></offer>
        <offer available="true"><name>Шарф</name><url>/product/4/</url>
          <price>450.01</price><currencyId>RUB</currencyId></offer>
        """);
    assertThat(catalog.select(xml, "Шарф"))
        .containsExactly(new Listing("Шарф", "https://www.ozon.ru/product/4/", 451, null));
  }

  @Test
  void prefersMatchingWordsAndDoesNotMatchInsideAnUnrelatedWord() {
    final String xml = feed("""
        <offer available="true"><name>Стопка</name><url>/product/5/</url>
          <price>300</price><currencyId>RUB</currencyId></offer>
        <offer available="true"><name>Топ женский</name><url>/product/6/</url>
          <price>500</price><currencyId>RUB</currencyId></offer>
        <offer available="true"><typePrefix>Топ</typePrefix><vendor>Мода</vendor>
          <model>Чёрный</model><url>/product/7/</url>
          <price>800</price><currencyId>RUB</currencyId><count>1</count></offer>
        """);
    assertThat(catalog.select(xml, "топ черный")).extracting(Listing::name)
        .containsExactly("Топ Мода Чёрный", "Топ женский");
  }

  @Test
  void rejectsFutureDates() {
    final String xml = "<yml_catalog date=\"%s\"/>".formatted(CLOCK.instant().plusSeconds(600));
    assertThatThrownBy(() -> catalog.select(xml, "Шарф")).isInstanceOf(IllegalArgumentException.class);
  }

  private static String feed(final String offers) {
    return "<yml_catalog date=\"%s\"><shop><offers>%s</offers></shop></yml_catalog>"
        .formatted(CLOCK.instant().minusSeconds(1), offers);
  }
}
