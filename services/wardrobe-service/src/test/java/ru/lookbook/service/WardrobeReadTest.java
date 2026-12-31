package ru.lookbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.domain.PageRequest;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.lookbook.entity.Garment;
import ru.lookbook.repository.GarmentRepository;
import ru.lookbook.repository.OperationRepository;

/** Проверяет пропуск лишних операций при открытии гардероба. */
class WardrobeReadTest {
  private static final long OWNER = 15L;
  private final GarmentRepository garments =
      Mockito.mock(GarmentRepository.class, Mockito.CALLS_REAL_METHODS);
  private final WardrobeService service =
      new WardrobeService(garments, null, null, null, null, null, null, null);

  @Test
  void completedDemoIsNotSubmittedAgain() {
    final var operations = Mockito.mock(OperationRepository.class);
    final var importer = Mockito.mock(ImportService.class);
    Mockito.when(operations.existsByOwnerAndRequestKeyAndChangesIsNull(OWNER, DemoService.REQUEST_KEY))
        .thenReturn(Mono.just(true));
    new DemoService(importer, operations).seed(OWNER).block();
    Mockito.verifyNoInteractions(importer);
  }

  @Test
  void completeResultsDoNotNeedCount() {
    Mockito.when(garments.findByOwnerAndDemoOrderByIdAsc(OWNER, false))
        .thenReturn(Flux.just(Mockito.mock(Garment.class)));
    Mockito.when(garments.findByOwnerAndDemoOrderByIdDesc(OWNER, false, PageRequest.of(0, 2)))
        .thenReturn(Flux.empty());
    assertThat(service.list(OWNER, false, 0, 0).block().total()).isOne();
    assertThat(service.page(OWNER, false, 0, 2).block().total()).isZero();
    Mockito.verify(garments, Mockito.never()).countByOwnerAndDemo(OWNER, false);
  }

  @Test
  void fullAndOutOfRangePagesReportTotal() {
    Mockito.when(garments.findByOwnerAndDemoOrderByIdDesc(OWNER, false, PageRequest.of(0, 1)))
        .thenReturn(Flux.just(Mockito.mock(Garment.class)));
    Mockito.when(garments.findByOwnerAndDemoOrderByIdDesc(OWNER, false, PageRequest.of(4, 2)))
        .thenReturn(Flux.empty());
    Mockito.when(garments.countByOwnerAndDemo(OWNER, false)).thenReturn(Mono.just(3L));
    assertThat(service.page(OWNER, false, 0, 1).block().total()).isEqualTo(3L);
    assertThat(service.page(OWNER, false, 4, 2).block().total()).isEqualTo(3L);
  }
}
