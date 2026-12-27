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
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.PhotoRecipe;
import ru.lookbook.dto.PhotoRecipe.Action;
import ru.lookbook.dto.PhotoRecipe.Mode;
import ru.lookbook.dto.PhotoRecipe.Step;
import ru.lookbook.entity.RecipeIndex;
import ru.lookbook.service.FlatTemplateService.Shape;

/** Проверяет исполнение шаблонов без ONNX и возврат к анализу в неоднозначных случаях. */
class PhotoRecipeTest {
  private final PhotoRenderingService render = new PhotoRenderingService(new WornClothingService());
  private final FlatTemplateService templates = new FlatTemplateService(render);
  private final PhotoAnalysisService analysis = Mockito.mock(PhotoAnalysisService.class);
  private final PhotoRecipeStore store = Mockito.mock(PhotoRecipeStore.class);
  private final DraftService drafts = Mockito.mock(DraftService.class);
  private final PhotoService photos = new PhotoService(drafts, analysis, render, store, templates);

  @Test
  void newFabricAndPositionUseNewPixelsWithoutOpeningModels() throws Exception {
    var red = tee(java.awt.Color.RED, 0);
    var shape = templates.measure(red);
    var step = new Step(Action.ISOLATE, Kind.TEE, Color.RED, shape.pixels().toByteArray(), null);
    var example = render.execute(red, step);
    var signature = templates.signature(shape, List.of(example));
    assertThat(signature).isNotBlank();
    var index = entry(signature, Kind.TEE);
    var recipe = new PhotoRecipe(PhotoRecipe.VERSION, "first", Mode.SPLIT, List.of(step));
    Mockito.when(store.templates()).thenReturn(List.of(index));
    Mockito.when(store.load(index, Mode.SPLIT)).thenReturn(recipe);
    var next = photos.split(file(tee(java.awt.Color.BLUE, 20))).getFirst();
    assertThat(next.kind()).isEqualTo(Kind.TEE);
    assertThat(next.color()).isEqualTo(Color.BLUE);
    Mockito.verifyNoInteractions(analysis);
    Mockito.verify(store, Mockito.never()).save(Mockito.any(), Mockito.any());
    Mockito.verify(drafts).put(Mockito.eq(next.draft()), Mockito.any());
  }

  @Test
  void exactMatchUsesScriptBeforeShapeAnalysis() throws Exception {
    var red = tee(java.awt.Color.RED, 0);
    var step = new Step(Action.WORN, Kind.TEE, Color.RED,
        templates.measure(red).pixels().toByteArray(), null);
    var recipe = new PhotoRecipe(PhotoRecipe.VERSION, "same", Mode.SPLIT, List.of(step));
    var index = entry(null, null);
    Mockito.when(store.fingerprint(Mockito.any(), Mockito.eq(Mode.SPLIT))).thenReturn("same");
    Mockito.when(store.exact("same")).thenReturn(index);
    Mockito.when(store.load(index, Mode.SPLIT)).thenReturn(recipe);
    var first = photos.split(file(red)).getFirst();
    assertThat(first.projection()).isNotNull();
    Mockito.verifyNoInteractions(analysis);
    Mockito.verify(store, Mockito.never()).templates();
  }

  @Test
  void uncertainOrMultipleObjectsRequireNewAnalysis() throws Exception {
    var input = tee(java.awt.Color.RED, 0);
    Shape shape = templates.measure(input);
    String signature = java.util.Base64.getEncoder().encodeToString(shape.signature().toByteArray());
    var tee = entry(signature, Kind.TEE);
    Mockito.when(store.templates()).thenReturn(List.of(tee, entry(signature, Kind.SHIRT)));
    photos.split(file(input));
    Mockito.when(store.templates()).thenReturn(List.of(tee));
    var g = input.createGraphics();
    g.setColor(java.awt.Color.GREEN);
    g.fillRect(160, 320, 176, 88);
    g.dispose();
    assertThat(templates.match(templates.measure(input), List.of(tee))).isNull();
    photos.split(file(input));
    g = input.createGraphics();
    g.setColor(java.awt.Color.BLACK);
    g.fillRect(20, 350, 60, 60);
    g.dispose();
    assertThat(templates.measure(input)).isNull();
    photos.split(file(input));
    Mockito.verify(analysis, Mockito.times(3)).analyze(Mockito.any(), Mockito.eq(Mode.SPLIT));
    Mockito.verify(store, Mockito.never()).load(Mockito.any(), Mockito.any());
  }

  @Test
  void rejectsWrongVersionModeAndOversizedMasks() {
    var step = new Step(Action.RETOUCH, Kind.JEANS, Color.BLUE, null, null);
    assertThatThrownBy(() -> new PhotoRecipe(0, "old", Mode.RETOUCH, List.of(step)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new PhotoRecipe(PhotoRecipe.VERSION, "x", Mode.SPLIT, List.of(step)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Step(Action.ISOLATE, Kind.TEE, Color.RED, new byte[40000], null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static RecipeIndex entry(String signature, Kind kind) {
    return new RecipeIndex(1L, 1, null, PhotoRecipe.VERSION, "first", "checksum", signature, kind);
  }

  private static MockMultipartFile file(BufferedImage input) throws Exception {
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(input, "png", bytes);
    return new MockMultipartFile("file", bytes.toByteArray());
  }

  private static BufferedImage tee(java.awt.Color color, int shift) {
    var image = new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    g.setColor(java.awt.Color.WHITE);
    g.fillRect(0, 0, 512, 512);
    g.setColor(color);
    g.fillRect(80 + shift, 100, 352, 96);
    g.fillRect(176 + shift, 100, 160, 300);
    g.dispose();
    return image;
  }
}
