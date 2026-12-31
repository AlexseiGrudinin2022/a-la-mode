package ru.lookbook.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Edit;
import ru.lookbook.repository.OperationRepository;

/** Примеры создаются при первом обращении. Повторный запуск не восстанавливает удалённые вещи. */
@Service
@RequiredArgsConstructor
class DemoService {
  static final String REQUEST_KEY = "demo";
  private static final List<Edit> SAMPLES =
      List.of(
          new Edit("Базовая футболка", Kind.TEE, Color.WHITE, Style.CASUAL, false, null),
          new Edit("Прямые джинсы", Kind.JEANS, Color.BLUE, Style.CASUAL, true, null),
          new Edit("Кожаная косуха", Kind.JACKET, Color.BLACK, Style.BOLD, false, null),
          new Edit("Белые кеды", Kind.SNEAKERS, Color.WHITE, Style.SPORT, false, null),
          new Edit("Вязаный свитер", Kind.KNIT, Color.BEIGE, Style.CASUAL, true, null),
          new Edit("Сумка-багет", Kind.BAG, Color.BLACK, Style.CLASSIC, false, null),
          new Edit("Рубашка оверсайз", Kind.SHIRT, Color.SKY, Style.CLASSIC, false, null),
          new Edit("Брюки со стрелками", Kind.PANTS, Color.BLACK, Style.CLASSIC, false, null),
          new Edit("Платье мини", Kind.DRESS, Color.BLACK, Style.EVENING, true, null),
          new Edit("Ботинки челси", Kind.BOOTS, Color.BLACK, Style.BOLD, false, null),
          new Edit("Солнцезащитные очки", Kind.GLASSES, Color.BROWN, Style.CASUAL, false, null),
          new Edit("Бомбер", Kind.JACKET, Color.KHAKI, Style.SPORT, false, null)).reversed();

  private final ImportService importer;
  private final OperationRepository operations;

  Mono<Void> seed(final long owner) {
    return operations.existsByOwnerAndRequestKeyAndChangesIsNull(owner, REQUEST_KEY)
        .flatMap(done -> done ? Mono.empty() : importer.submit(owner, SAMPLES, null, true).then());
  }
}
