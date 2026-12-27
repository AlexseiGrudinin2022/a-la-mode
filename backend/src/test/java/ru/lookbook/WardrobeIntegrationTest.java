package ru.lookbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.EventIcon;
import ru.lookbook.dto.Catalog.Group;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Role;
import ru.lookbook.dto.Catalog.Season;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Edit;
import ru.lookbook.dto.Dto.EventRule;
import ru.lookbook.dto.Dto.Item;
import ru.lookbook.dto.Dto.Order;
import ru.lookbook.dto.Dto.Plan;
import ru.lookbook.dto.Dto.Preview;
import ru.lookbook.dto.Dto.Product;
import ru.lookbook.dto.Dto.Save;
import ru.lookbook.dto.Dto.Settings;
import ru.lookbook.repository.ObjectRepository;
import ru.lookbook.repository.RecipeRepository;
import ru.lookbook.service.AccountService;
import ru.lookbook.service.CatalogConfigService;
import ru.lookbook.service.CollageService;
import ru.lookbook.service.DraftService;
import ru.lookbook.service.OutfitService;
import ru.lookbook.service.PhotoService;
import ru.lookbook.service.PhotoViewService;
import ru.lookbook.service.SettingsService;
import ru.lookbook.service.ShoppingService;
import ru.lookbook.service.WardrobeService;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:wardrobe;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.hibernate.ddl-auto=none",
      "app.admin.password=admin-test-only"
    })
@AutoConfigureMockMvc
@Transactional
@Import(WardrobeIntegrationTest.Storage.class)
class WardrobeIntegrationTest {
  private static final List<String> EVENTS =
      List.of("CAFE", "CONCERT", "WALK", "OFFICE", "DATE", "PARTY");
  @Autowired CatalogConfigService config;

  @Test
  void publicApiAndProtectedRoutes(@Autowired MockMvc http) throws Exception {
    clear();
    http.perform(get("/api/health"))
        .andExpect(MockMvcResultMatchers.status().isOk());
    http.perform(get("/api/auth/session"))
        .andExpect(MockMvcResultMatchers.status().isOk())
        .andExpect(MockMvcResultMatchers.jsonPath("$.csrf").isNotEmpty())
        .andExpect(MockMvcResultMatchers.jsonPath("$.registration").isBoolean());
    http.perform(get("/api/admin/users"))
        .andExpect(MockMvcResultMatchers.status().isUnauthorized());
    http.perform(get("/api/openapi"))
        .andExpect(MockMvcResultMatchers.status().isUnauthorized());
  }

  @TestConfiguration
  static class Storage {
    @Bean
    ObjectRepository testObjects() {
      return new ObjectRepository() {
        private final Map<String, byte[]> data = new HashMap<>();

        public void put(String bucket, String key, byte[] bytes, String mediaType) {
          data.put(bucket + "/" + key, bytes);
        }

        public byte[] read(String bucket, String key, int limit) {
          var bytes = data.get(bucket + "/" + key);
          return bytes == null || bytes.length <= limit ? bytes : java.util.Arrays.copyOf(bytes, limit);
        }

        public void remove(String bucket, String key) {
          data.remove(bucket + "/" + key);
        }
      };
    }
  }

  @org.junit.jupiter.api.BeforeEach
  void adminContext() {
    var user = new ru.lookbook.dto.Dto.Account(1L, "admin", Role.ADMIN);
    org.springframework.security.core.context.SecurityContextHolder.getContext()
        .setAuthentication(
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                .authenticated(user, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
  }

  @org.junit.jupiter.api.AfterEach
  void clear() {
    org.springframework.security.core.context.SecurityContextHolder.clearContext();
  }

  @Autowired CollageService collages;
  @Autowired RecipeRepository recipes;
  @Autowired ObjectRepository objects;

  @Test
  void splitPreviewExclusionAndSeparateRecords() throws Exception {
    var composite =
        new java.awt.image.BufferedImage(1086, 362, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var graphics = composite.createGraphics();
    for (int i = 0; i < 3; i++) {
      var file = new ClassPathResource("demo/0" + (i + 1) + ".png");
      try (var stream = file.getInputStream()) {
        graphics.drawImage(ImageIO.read(stream), 362 * i, 0, null);
      }
    }
    graphics.dispose();
    var buffer = new java.io.ByteArrayOutputStream();
    ImageIO.write(composite, "jpeg", buffer);
    var previews = photos.split(new MockMultipartFile("file", buffer.toByteArray()));
    assertThat(previews)
        .extracting(Preview::kind)
        .containsExactlyInAnyOrder(Kind.TEE, Kind.JEANS, Kind.JACKET);
    var repeated = photos.split(new MockMultipartFile("file", buffer.toByteArray()));
    assertThat(recipes.count()).isEqualTo(1);
    assertThat(repeated).hasSameSizeAs(previews);
    for (int i = 0; i < repeated.size(); i++) {
      assertRepeatedPhoto(previews.get(i), repeated.get(i));
    }
    var keep =
        previews.stream()
            .filter(p -> p.kind() != Kind.JACKET)
            .map(p -> new Edit(p.kind().label, p.kind(), p.color(), Style.CASUAL, false, p.draft()))
            .toList();
    var saved = wardrobe.createBatch(keep);
    assertThat(wardrobe.all(false))
        .extracting(Item::kind)
        .containsExactlyInAnyOrder(Kind.TEE, Kind.JEANS);
    assertThat(saved).extracting(Item::photoId).doesNotHaveDuplicates();
    var tee = saved.stream().filter(i -> i.kind() == Kind.TEE).findFirst().orElseThrow();
    var picture = ImageIO.read(new ByteArrayInputStream(views.read(tee.photoId()).data()));
    int darkPixels = 0;
    for (int y = 0; y < 800; y++) {
      for (int x = 0; x < 800; x++) {
        if ((picture.getRGB(x, y) & 255) < 85) {
          darkPixels++;
        }
      }
    }
    assertThat(darkPixels).isLessThan(500);
  }

  @Test
  void collageUsesOnlyRequestedWardrobeItems() throws Exception {
    for (var event : EVENTS) {
      var look = outfits.generate(new Plan(event, true, 0));
      var file = collages.render(look.items().stream().map(Item::id).toList());
      assertThat(file.mediaType()).isEqualTo("image/png");
      var image = ImageIO.read(new ByteArrayInputStream(file.data()));
      assertThat(image.getWidth()).isEqualTo(1000);
      assertThat(image.getHeight()).isEqualTo(1400);
      assertThat(image.getRGB(0, 0) & 0xffffff).isEqualTo(0xffffff);
      assertThat(file.data().length).isGreaterThan(10000);
    }
    assertThatThrownBy(() -> collages.render(List.of(-1L)))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Autowired WardrobeService wardrobe;
  @Autowired PhotoService photos;
  @Autowired PhotoViewService views;
  @Autowired DraftService drafts;
  @Autowired OutfitService outfits;
  @Autowired ShoppingService shopping;

  @Autowired SettingsService settings;

  private Settings events(List<EventRule> rules) {
    var previous = settings.current();
    return settings
        .change(
            new Settings(
                previous.revision(),
                previous.categories(),
                previous.weather(),
                rules,
                previous.offers(),
                previous.limit(),
                previous.registration()))
        .settings();
  }

  @Test
  void customEventSurvivesRenamingAndKeepsSavedItemsWhenDeleted() {
    var original = settings.current();
    var rule =
        new EventRule(
            null,
            "Вернисаж",
            true,
            EventIcon.STAR,
            List.of(Style.CLASSIC),
            List.of(Color.BLACK),
            List.of(Group.UPPER, Group.LOWER),
            List.of(),
            List.of(),
            false,
            false,
            "Совет",
            List.of("puffer"),
            false,
            List.of(1L));
    var created = events(List.of(rule)).events().getFirst();
    assertThat(created.id()).hasSize(32);
    var plan = new Plan(created.id(), true, 0, Season.WINTER, -45);
    var look = outfits.generate(plan);
    assertThat(look.items())
        .extracting(i -> i.kind().group)
        .containsExactly(Group.UPPER, Group.LOWER);
    assertThat(look.temperature()).isNull();
    assertThat(look.season()).isNull();
    assertThat(look.tip()).isEqualTo("Совет");
    assertThat(look.suggestions()).extracting(Product::id).containsExactly("puffer");
    var saved =
        outfits.save(new Save(created.id(), true, look.items().stream().map(Item::id).toList()));
    events(
        List.of(
            new EventRule(
                created.id(),
                "Выставка",
                true,
                created.icon(),
                created.styles(),
                created.colors(),
                created.required(),
                created.optional(),
                created.accessories(),
                true,
                false,
                "",
                List.of(),
                false,
                List.of())));
    assertThat(config.config().occasions().getFirst().label()).isEqualTo("Выставка");
    assertThat(outfits.saved(true).getFirst().occasion()).isEqualTo(created.id());
    events(original.events());
    var previous = outfits.saved(true).getFirst();
    assertThat(previous.occasion()).isEmpty();
    assertThat(previous.items()).isEqualTo(saved.items());
    assertThat(previous.suggestions()).isEmpty();
    assertThatThrownBy(() -> outfits.generate(plan)).isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void missingRequiredGroupBlocksSavingIncompleteOutfit() {
    var rule =
        new EventRule(
            null,
            "Выставка",
            true,
            EventIcon.CAMERA,
            List.of(),
            List.of(),
            List.of(Group.UPPER, Group.LOWER),
            List.of(),
            List.of(),
            false,
            false,
            "",
            List.of(),
            false,
            List.of());
    var key = events(List.of(rule)).events().getFirst().id();
    assertThat(outfits.generate(new Plan(key, false, 0)).missing()).containsExactly("Верх", "Низ");
    var top =
        wardrobe.all(true).stream()
            .filter(i -> i.kind().group == Group.UPPER)
            .findFirst()
            .orElseThrow();
    assertThatThrownBy(() -> outfits.save(new Save(key, true, List.of(top.id()))))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void allOccasionsUseRealItemsAndProvideOzonAlternatives() {
    var all = wardrobe.all(true);
    assertThat(all).hasSize(12);
    for (var event : EVENTS) {
      var look = outfits.generate(new Plan(event, true, 0));
      assertThat(look.items()).isNotEmpty().isSubsetOf(all);
      assertThat(look.items().stream().map(i -> i.kind().group)).doesNotHaveDuplicates();
      assertThat(look.suggestions())
          .isNotEmpty()
          .allSatisfy(
              p -> {
                assertThat(p.url()).startsWith("https://www.ozon.ru/product/");
                assertThat(p.search()).contains("/search/?text=");
              });
    }
    var dress = outfits.generate(new Plan("DATE", true, 0, Season.SPRING, 18));
    assertThat(dress.items())
        .extracting(i -> i.kind().group)
        .contains(Group.DRESS)
        .doesNotContain(Group.UPPER, Group.LOWER);
    var first = outfits.generate(new Plan("CONCERT", true, 0));
    assertThat(outfits.generate(new Plan("CONCERT", true, 1)).items()).isNotEqualTo(first.items());
  }

  @Test
  void temperatureTakesPriorityAndIsSavedWithTheOutfit() {
    var cold = outfits.generate(new Plan("WALK", true, 0, Season.SUMMER, -8));
    var hot = outfits.generate(new Plan("WALK", true, 0, Season.WINTER, 31));
    assertThat(cold.items())
        .extracting(Item::kind)
        .contains(Kind.KNIT, Kind.BOOTS)
        .doesNotContain(Kind.JACKET);
    assertThat(cold.suggestions()).extracting(Product::id).contains("puffer").doesNotContain("cap");
    assertThat(hot.suggestions()).extracting(Product::id).contains("cap");
    assertThat(hot.items())
        .extracting(Item::kind)
        .contains(Kind.SNEAKERS)
        .doesNotContain(Kind.KNIT, Kind.JACKET, Kind.BOOTS);
    assertThat(hot.suggestions())
        .extracting(Product::id)
        .doesNotContain("puffer", "jacket", "knit");
    outfits.save(
        new Save(
            cold.occasion(),
            true,
            cold.items().stream().map(Item::id).toList(),
            cold.season(),
            cold.temperature()));
    var saved = outfits.saved(true).getFirst();
    assertThat(saved.temperature()).isEqualTo(-8);
    assertThat(saved.season()).isEqualTo(Season.SUMMER);
    assertThat(saved.suggestions()).isEqualTo(cold.suggestions());
  }

  @Test
  void seasonsAreUsefulWithoutAnyWeatherRequest() {
    var winter = outfits.generate(new Plan("CAFE", true, 0, Season.WINTER, null));
    var summer = outfits.generate(new Plan("CAFE", true, 0, Season.SUMMER, null));
    assertThat(winter.items()).extracting(Item::kind).contains(Kind.KNIT, Kind.BOOTS);
    assertThat(summer.items())
        .extracting(Item::kind)
        .doesNotContain(Kind.JACKET, Kind.KNIT, Kind.BOOTS);
    assertThat(summer.temperature()).isNull();
  }

  @Test
  void sparseWardrobeNeverBorrowsExamples() {
    var empty = outfits.generate(new Plan("CAFE", false, 0));
    assertThat(empty.items()).isEmpty();
    assertThat(empty.suggestions()).hasSize(3);
    assertThatThrownBy(
            () ->
                outfits.save(new Save("CAFE", false, List.of(wardrobe.all(true).getFirst().id()))))
        .isInstanceOf(ResponseStatusException.class);
  }

  private void assertRepeatedPhoto(Preview first, Preview second) {
    assertThat(second.draft()).isNotEqualTo(first.draft());
    assertThat(second.image().equals(first.image())).isTrue();
    assertThat(second.kind()).isEqualTo(first.kind());
    assertThat(second.color()).isEqualTo(first.color());
    assertThat(second.projection()).isEqualTo(first.projection());
  }

  @Test
  void corruptedRecipeIsRebuiltAndEditorModesRemainIndependent() throws Exception {
    var file = new MockMultipartFile("file", new ClassPathResource("demo/02.png").getContentAsByteArray());
    var first = photos.analyze(file);
    var old = recipes.findAll().getFirst().getFile();
    assertThat(old.getObjectKey()).startsWith("users/1/recipes/v1/").endsWith(".json.gz");
    objects.put(old.getBucket(), old.getObjectKey(), new byte[] {1}, old.getMediaType());
    assertRepeatedPhoto(first, photos.analyze(file));
    var replaced = recipes.findAll().getFirst().getFile();
    assertThat(replaced.getId()).isNotEqualTo(old.getId());
    var retouched = photos.retouch(file);
    assertRepeatedPhoto(retouched, photos.retouch(file));
    assertThat(recipes.count()).isEqualTo(2);
  }

  @Test
  void uploadClassifyEditFavoriteSaveAndDelete() throws Exception {
    byte[] source = new ClassPathResource("demo/02.png").getContentAsByteArray();
    var preview = photos.analyze(new MockMultipartFile("file", source));
    assertThat(preview.kind()).isEqualTo(Kind.JEANS);
    assertThat(preview.color()).isEqualTo(Color.BLUE);
    assertRepeatedPhoto(preview, photos.analyze(new MockMultipartFile("file", source)));
    var item =
        wardrobe.create(
            new Edit(
                "Джинсы", preview.kind(), preview.color(), Style.CASUAL, false, preview.draft()));
    var photo = ImageIO.read(new ByteArrayInputStream(views.read(item.photoId()).data()));
    assertThat(photo.getWidth()).isEqualTo(800);
    assertThat(photo.getRGB(0, 0) & 0xffffff).isEqualTo(0xffffff);
    assertThat(config.config().hasPersonal()).isTrue();
    wardrobe.update(
        item.id(), new Edit("Мои джинсы", Kind.JEANS, Color.SKY, Style.CASUAL, false, null));
    wardrobe.favorite(item.id(), true);
    assertThat(wardrobe.page(false, 0, 10).items().getFirst().favorite()).isTrue();
    outfits.save(new Save("WALK", false, List.of(item.id())));
    assertThat(outfits.saved(false).getFirst().items().getFirst().name()).isEqualTo("Мои джинсы");
    wardrobe.delete(item.id());
    assertThat(outfits.saved(false)).isEmpty();
    assertThat(wardrobe.all(false)).isEmpty();
    assertThatThrownBy(() -> views.read(item.photoId()))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void invalidPhotoCannotCreateItem() {
    assertThatThrownBy(() -> photos.analyze(new MockMultipartFile("file", new byte[] {0, 1, 2})))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> drafts.draft(UUID.randomUUID()))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Autowired AccountService accounts;

  @Test
  void browserRgbaRetouchProducesNonEmptyJpegWithoutMovingTheEdges() throws Exception {
    var png =
        new java.awt.image.BufferedImage(800, 800, java.awt.image.BufferedImage.TYPE_INT_ARGB);
    var g = png.createGraphics();
    g.setColor(java.awt.Color.WHITE);
    g.fillRect(0, 0, 800, 800);
    g.setColor(java.awt.Color.RED);
    g.fillRect(33, 75, 400, 460);
    g.dispose();
    var out = new java.io.ByteArrayOutputStream();
    ImageIO.write(png, "png", out);
    var preview = photos.retouch(new MockMultipartFile("file", out.toByteArray()));
    var image = ImageIO.read(new ByteArrayInputStream(drafts.draft(preview.draft())));
    assertThat(image.getWidth()).isEqualTo(800);
    assertThat(image.getRGB(40, 100) & 255).isLessThan(20);
    assertThat(image.getRGB(15, 100) & 255).isGreaterThan(240);
  }

  @Test
  void visitorHasIsolatedItemsPhotosLooksDraftsAndPurchases() throws Exception {
    var old = wardrobe.all(true).getFirst();
    var draft =
        photos.analyze(
            new MockMultipartFile(
                "file", new ClassPathResource("demo/02.png").getContentAsByteArray()));
    var key = outfits.generate(new Plan("CAFE", true, 0)).suggestions().getFirst().id();
    var purchase = shopping.put(new ru.lookbook.dto.Dto.Order(key, true, true));
    var look = outfits.save(new Save("CAFE", true, List.of(old.id())));
    var visitor =
        accounts.register(
            new ru.lookbook.dto.Dto.Credentials("visitor", "visitor-password"),
            new org.springframework.mock.web.MockHttpServletRequest());
    assertThat(visitor.role()).isEqualTo(Role.VISITOR);
    org.springframework.security.core.context.SecurityContextHolder.getContext()
        .setAuthentication(
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                .authenticated(visitor, null, List.of()));
    var own = photos.analyze(
        new MockMultipartFile("file", new ClassPathResource("demo/02.png").getContentAsByteArray()));
    assertRepeatedPhoto(draft, own);
    assertThat(recipes.findAll()).extracting(ru.lookbook.entity.RecipeIndex::getOwnerId)
        .containsExactlyInAnyOrder(1L, visitor.id());
    assertThat(wardrobe.all(true)).hasSize(12).doesNotContain(old);
    assertThatThrownBy(() -> views.read(old.photoId())).isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> drafts.draft(draft.draft()))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> wardrobe.favorite(old.id(), true))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> collages.render(List.of(old.id())))
        .isInstanceOf(ResponseStatusException.class);
    assertThat(outfits.saved(true)).isEmpty();
    outfits.delete(look.id());
    shopping.delete(purchase.id());
    assertThat(shopping.put(new ru.lookbook.dto.Dto.Order(key, true, false)).id())
        .isNotEqualTo(purchase.id());
    adminContext();
    assertThat(outfits.saved(true)).hasSize(1);
    assertThat(shopping.list(true)).containsExactly(purchase);
  }

  @Test
  void shoppingIsScopedAndIdempotent() {
    var saved = shopping.put(new Order("scarf", true, false));
    shopping.put(new Order("scarf", true, true));
    assertThat(shopping.list(false)).isEmpty();
    assertThat(shopping.list(true)).hasSize(1);
    assertThat(shopping.list(true).getFirst().bought()).isTrue();
    shopping.delete(saved.id());
    assertThat(shopping.list(true)).isEmpty();
    assertThatThrownBy(() -> shopping.put(new Order("bad", false, false)))
        .isInstanceOf(ResponseStatusException.class);
  }
}
