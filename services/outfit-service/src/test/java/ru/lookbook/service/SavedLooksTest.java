package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Dto;
import ru.lookbook.entity.Look;
import ru.lookbook.repository.LookRepository;

/** Проверяет число чтений гардероба и порядок вещей при восстановлении образов. */
class SavedLooksTest {
  private static final long OWNER = 45L;
  private final LookRepository repository = Mockito.mock(LookRepository.class);
  private final WardrobeClient wardrobe = Mockito.mock(WardrobeClient.class);
  private final SettingsService settings = Mockito.mock(SettingsService.class);
  private final OutfitService outfits =
      new OutfitService(wardrobe, Mockito.mock(OccasionService.class), null, null, repository, null, settings);

  private Flux<Dto.Look> saved(final Look... looks) {
    Mockito.when(repository.findByOwnerAndDemoOrderByIdDesc(OWNER, false)).thenReturn(Flux.fromArray(looks));
    Mockito.when(settings.current()).thenReturn(Mono.just(Mockito.mock(Dto.Settings.class)));
    return outfits.saved(OWNER, false);
  }

  @Test
  void emptyListSkipsInventory() {
    assertThat(saved().collectList().block()).isEmpty();
    Mockito.verifyNoInteractions(wardrobe);
  }

  @Test
  void readsOnlyOnceAndSkipsMissingItems() {
    final var reads = new AtomicInteger();
    final var first = item(1L);
    final var second = item(2L);
    Mockito.when(wardrobe.all(OWNER, false))
        .thenReturn(
            Mono.fromSupplier(
                () -> {
                  reads.incrementAndGet();
                  return List.of(first, second);
                }));

    final var result =
        saved(look(30L, 2L, 1L), look(20L, 3L), look(10L, 1L)).collectList().block();

    assertThat(result).extracting(Dto.Look::id).containsExactly(30L, 10L);
    assertThat(result.getFirst().items()).containsExactly(second, first);
    assertThat(result.getLast().items()).containsExactly(first);
    Mockito.verify(wardrobe).all(OWNER, false);
    assertThat(reads).hasValue(1);
  }

  private static Dto.Item item(final long id) {
    return new Dto.Item(id, "Тест", null, null, null, false, false, null, null, null);
  }

  private static Look look(final long id, final Long... items) {
    return new Look(id, OWNER, false, "REMOVED", null, null, List.of(items));
  }
}
