package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto;
import ru.lookbook.dto.Dto.Item;

/** Проверки на небольшом гардеробе с настоящим каталогом событий и предложений. */
class WinterOutfitTest {
  private final SeasonalStyleService climate = new SeasonalStyleService();
  private final OutfitSelectionService selection = new OutfitSelectionService(climate);
  private final Item boots = item("Старые ботинки", Kind.BOOTS, Color.BLACK, Style.CASUAL);
  private final Item jacket = item("Куртка", Kind.JACKET, Color.KHAKI, Style.CASUAL);
  private final Item jeans = item("Джинсы", Kind.JEANS, Color.BLUE, Style.CASUAL);
  private final Item pants = item("Брюки со стрелками", Kind.PANTS, Color.BLACK, Style.CLASSIC);
  private final List<Item> wardrobe = List.of(boots, pants, jeans, jacket);
  private Dto.Settings settings;
  private OutfitPurchaseService purchases;

  @BeforeEach
  void setup() throws IOException {
    final var mapper = new ObjectMapper();
    final var catalog = new ProductCatalogService(mapper);
    final var links = new ProductLinks(catalog, new StoreDirectory("ozon"));
    settings =
        new Dto.Settings(
            0L,
            List.of(),
            SeasonalStyleService.DEFAULTS,
            new OccasionService(mapper).defaults(),
            catalog.defaults(),
            3,
            true);
    purchases = new OutfitPurchaseService(links, climate);
  }

  private static Item item(
      final String name, final Kind kind, final Color color, final Style style) {
    return new Item(
        (long) kind.ordinal(), name, kind, color, style, false, false, null, null, null);
  }

  private Dto.EventRule event(final String id) {
    return settings.events().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
  }

  private List<Item> selected(final String id, final int variant, final List<Item> items) {
    return selection.select(
        items,
        new Dto.Plan(id, false, variant, Season.WINTER, 1),
        event(id),
        climate.conditions(Season.WINTER, 1, settings.weather()));
  }

  private List<Dto.Product> products(final String id, final int degrees, final List<Item> items) {
    final var conditions = climate.conditions(Season.WINTER, degrees, settings.weather());
    final var chosen =
        selection.select(
            items, new Dto.Plan(id, false, 0, Season.WINTER, degrees), event(id), conditions);
    return purchases.suggest(settings, event(id), chosen, items, conditions);
  }

  @Test
  void oneDegreePrefersJeansForWalkAndTrousersForOffice() {
    assertThat(selected("WALK", 0, wardrobe)).containsExactly(jeans, boots, jacket);
    assertThat(selected("WALK", 1, wardrobe)).containsExactly(pants, boots, jacket);
    assertThat(selected("OFFICE", 0, wardrobe)).containsExactly(pants, boots, jacket);
  }

  @Test
  void choosesBeigeForKhakiAndAvoidsDuplicateCoatAndShoes() {
    final var offers = products("WALK", 1, wardrobe);
    assertThat(offers).extracting(Dto.Product::id).containsExactly("knit", "beanie");
    assertThat(offers.getFirst().details()).contains("бежевый");
    assertThat(offers.getFirst().reason()).contains("хаки");
    assertThat(products("CAFE", 1, wardrobe)).extracting(Dto.Product::id).containsExactly("knit");
    assertThat(products("OFFICE", 1, wardrobe))
        .extracting(Dto.Product::id)
        .containsExactly("knit", "belt");
  }

  @Test
  void choosesOuterwearByWeatherWithoutManufacturerClaims() {
    final var light = item("Летняя ветровка", Kind.JACKET, Color.RED, Style.SPORT);
    final var list = List.of(boots, jeans, light);
    assertThat(products("WALK", 1, list))
        .extracting(Dto.Product::id)
        .containsExactly("greyKnit", "midseason", "beanie");
    assertThat(products("WALK", -12, list))
        .extracting(Dto.Product::id)
        .contains("puffer")
        .doesNotContain("midseason");
    assertThat(products("WALK", -35, list))
        .extracting(Dto.Product::id)
        .contains("puffer")
        .doesNotContain("midseason");
  }

  @Test
  void hatAndHoodieAreCountedByKindEvenWhenRenamed() {
    final var hood = item("Любимая", Kind.HOODIE, Color.GREY, Style.CASUAL);
    final var hat = item("Подарок", Kind.HAT, Color.BLACK, Style.CASUAL);
    assertThat(products("WALK", 1, List.of(boots, pants, jacket, hood, hat))).isEmpty();
    final var cap = item("Бейсболка", Kind.HAT, Color.BLACK, Style.CASUAL);
    assertThat(products("WALK", 1, List.of(boots, pants, jacket, hood, cap)))
        .extracting(Dto.Product::id)
        .containsExactly("beanie");
  }

  @Test
  void repeatedColorAndCompatibleStylesBreakTies() {
    final var bright = item("Яркие брюки", Kind.PANTS, Color.ORANGE, Style.CASUAL);
    final var blue = item("Синяя куртка", Kind.JACKET, Color.BLUE, Style.CASUAL);
    assertThat(selected("WALK", 0, List.of(bright, blue, jeans, boots)))
        .contains(jeans)
        .doesNotContain(bright);
    final var sporty = item("Спортивные", Kind.PANTS, Color.BLACK, Style.SPORT);
    final var formal = item("Туфли", Kind.BOOTS, Color.BLACK, Style.CLASSIC);
    assertThat(OutfitHarmony.score(List.of(formal, pants)))
        .isGreaterThan(OutfitHarmony.score(List.of(formal, sporty)));
  }

  @Test
  void changingSearchCriteriaChangesQuery() {
    final var changed = new Dto.Offer("knit", "Новый свитер", "хлопок", 5000, 4.5, true);
    final var changedRules =
        new Dto.Settings(
            1L, List.of(), settings.weather(), settings.events(), List.of(changed), 1, true);
    final var offers =
        purchases.suggest(
            changedRules,
            event("OFFICE"),
            selected("OFFICE", 0, wardrobe),
            wardrobe,
            climate.conditions(Season.WINTER, 1, settings.weather()));
    assertThat(offers).hasSize(1);
    final var actual = offers.getFirst();
    assertThat(actual.details()).isEqualTo("хлопок");
    assertThat(actual.reason()).doesNotContain("хаки");
    assertThat(actual.search()).contains("/search/");
    assertThat(java.net.URLDecoder.decode(actual.search(), java.nio.charset.StandardCharsets.UTF_8))
        .endsWith(changed.name() + " хлопок");
  }
}
