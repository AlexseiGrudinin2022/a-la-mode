package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.dto.PhotoRecipe.Step;
import ru.lookbook.entity.RecipeIndex;
import ru.lookbook.entity.StoredFile;
import ru.lookbook.service.FlatTemplateService.Shape;

/** Проверяет исполнение шаблонов без ONNX и возврат к анализу в неоднозначных случаях. */
class PhotoRecipeTest {
  private final PhotoRenderingService render = new PhotoRenderingService(new WornRenderer());
  private final FlatTemplateService templates = new FlatTemplateService(render);
  private final AnalysisPort analysis = Mockito.mock(AnalysisPort.class);
  private final PhotoRecipeStore store = Mockito.mock(PhotoRecipeStore.class);
  private final DraftService drafts = Mockito.mock(DraftService.class);
  private final PhotoService photos =
      new PhotoService(
          drafts,
          analysis,
          render,
          store,
          templates,
          new PhotoDecoder(),
          new io.micrometer.core.instrument.simple.SimpleMeterRegistry());

  @org.junit.jupiter.api.BeforeEach
  void setup() {
    Mockito.when(store.exact(Mockito.anyLong(), Mockito.any())).thenReturn(Mono.empty());
    Mockito.when(analysis.analyze(Mockito.any(), Mockito.any(), Mockito.anyInt(), Mockito.anyInt()))
        .thenReturn(Mono.just(List.of()));
  }

  @org.junit.jupiter.api.AfterEach
  void shutdown() {
    photos.close();
  }

  @Test
  void newFabricAndPositionUseNewPixelsWithoutOpeningModels() throws Exception {
    final var red = tee(java.awt.Color.RED, 0);
    final var shape = templates.measure(red);
    final var step =
        new Step(Action.ISOLATE, Kind.TEE, Color.RED, shape.pixels().toByteArray(), null);
    final var example = render.execute(red, step);
    final var signature = templates.signature(shape, List.of(example));
    assertThat(signature).isNotBlank();
    final var index = entry(signature, Kind.TEE);
    final var recipe = new PhotoRecipe(PhotoRecipe.VERSION, "first", Mode.SPLIT, List.of(step));
    Mockito.when(store.templates(1)).thenReturn(Mono.just(List.of(index)));
    Mockito.when(store.load(1, index, Mode.SPLIT)).thenReturn(Mono.just(recipe));
    final var next =
        photos
            .process(1, file(tee(java.awt.Color.BLUE, 20)).getBytes(), Mode.SPLIT)
            .block()
            .getFirst();
    assertThat(next.kind()).isEqualTo(Kind.TEE);
    assertThat(next.color()).isEqualTo(Color.BLUE);
    Mockito.verifyNoInteractions(analysis);
    Mockito.verify(store, Mockito.never()).save(Mockito.anyLong(), Mockito.any(), Mockito.any());
    Mockito.verify(drafts).put(Mockito.eq(1L), Mockito.eq(next.draft()), Mockito.any());
  }

  @Test
  void exactMatchUsesScriptBeforeShapeAnalysis() throws Exception {
    final var red = tee(java.awt.Color.RED, 0);
    final var step =
        new Step(
            Action.WORN, Kind.TEE, Color.RED, templates.measure(red).pixels().toByteArray(), null);
    final var recipe = new PhotoRecipe(PhotoRecipe.VERSION, "same", Mode.SPLIT, List.of(step));
    final var index = entry(null, null);
    Mockito.when(store.fingerprint(Mockito.any(), Mockito.eq(Mode.SPLIT))).thenReturn("same");
    Mockito.when(store.exact(1, "same")).thenReturn(Mono.just(index));
    Mockito.when(store.load(1, index, Mode.SPLIT)).thenReturn(Mono.just(recipe));
    final var first = photos.process(1, file(red).getBytes(), Mode.SPLIT).block().getFirst();
    assertThat(first.projection()).isNotNull();
    Mockito.verifyNoInteractions(analysis);
    Mockito.verify(store, Mockito.never()).templates(1);
  }

  @Test
  void uncertainOrMultipleObjectsRequireNewAnalysis() throws Exception {
    final var input = tee(java.awt.Color.RED, 0);
    final Shape shape = templates.measure(input);
    final String signature =
        java.util.Base64.getEncoder().encodeToString(shape.signature().toByteArray());
    final var tee = entry(signature, Kind.TEE);
    Mockito.when(store.templates(1))
        .thenReturn(Mono.just(List.of(tee, entry(signature, Kind.SHIRT))));
    photos.process(1, file(input).getBytes(), Mode.SPLIT).block();
    Mockito.when(store.templates(1)).thenReturn(Mono.just(List.of(tee)));
    var g = input.createGraphics();
    g.setColor(java.awt.Color.GREEN);
    g.fillRect(160, 320, 176, 88);
    g.dispose();
    assertThat(templates.match(templates.measure(input), List.of(tee))).isNull();
    photos.process(1, file(input).getBytes(), Mode.SPLIT).block();
    g = input.createGraphics();
    g.setColor(java.awt.Color.BLACK);
    g.fillRect(20, 350, 60, 60);
    g.dispose();
    assertThat(templates.measure(input)).isNull();
    photos.process(1, file(input).getBytes(), Mode.SPLIT).block();
    Mockito.verify(analysis, Mockito.times(3))
        .analyze(Mockito.any(), Mockito.eq(Mode.SPLIT), Mockito.anyInt(), Mockito.anyInt());
    Mockito.verify(store, Mockito.never()).load(Mockito.anyLong(), Mockito.any(), Mockito.any());
  }

  @Test
  void rejectsWrongVersionModeAndOversizedMasks() {
    final var step = new Step(Action.RETOUCH, Kind.JEANS, Color.BLUE, null, null);
    assertThatThrownBy(() -> new PhotoRecipe(0, "old", Mode.RETOUCH, List.of(step)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new PhotoRecipe(PhotoRecipe.VERSION, "x", Mode.SPLIT, List.of(step)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Step(Action.ISOLATE, Kind.TEE, Color.RED, new byte[40000], null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static RecipeIndex entry(final String signature, final Kind kind) {
    final var file = new StoredFile(1, "media", "users/1/recipe", "checksum", 1);
    return new RecipeIndex(file, PhotoRecipe.VERSION, "first", signature, kind);
  }

  private static MockMultipartFile file(final BufferedImage input) throws Exception {
    final var bytes = new ByteArrayOutputStream();
    ImageIO.write(input, "png", bytes);
    return new MockMultipartFile("file", bytes.toByteArray());
  }

  private static BufferedImage tee(final java.awt.Color color, final int shift) {
    final var image = new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB);
    final var g = image.createGraphics();
    g.setColor(java.awt.Color.WHITE);
    g.fillRect(0, 0, 512, 512);
    g.setColor(color);
    g.fillRect(80 + shift, 100, 352, 96);
    g.fillRect(176 + shift, 100, 160, 300);
    g.dispose();
    return image;
  }
}
