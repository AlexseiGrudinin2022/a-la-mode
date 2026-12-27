package ru.lookbook.service;

import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.lookbook.dto.Catalog.Color;
import ru.lookbook.dto.Catalog.Kind;
import ru.lookbook.dto.Catalog.Style;
import ru.lookbook.dto.Dto.Edit;
import ru.lookbook.repository.GarmentRepository;

/** Заполняет демонстрационный раздел отдельно для каждой учётной записи. */
@RequiredArgsConstructor
@Service
public class DemoService implements ApplicationRunner {
  private static final String PHOTO_PATH = "demo/%02d.png";
  private final GarmentRepository garments;
  private final WardrobeService service;

  /** Проверяет демонстрационный набор администратора при запуске. */
  @Override
  @Transactional
  public void run(ApplicationArguments args) throws IOException {
    seed(AccountService.ADMIN_ID);
  }

  /** Добавляет примеры только при отсутствии демонстрационных вещей владельца. */
  public void seed(long ownerId) throws IOException {
    if (garments.existsByOwnerIdAndDemo(ownerId, true)) {
      return;
    }
    var samples =
        new Edit[] {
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
          new Edit("Бомбер", Kind.JACKET, Color.KHAKI, Style.SPORT, false, null)
        };
    for (int i = samples.length; i > 0; i--) {
      var photo = new ClassPathResource(PHOTO_PATH.formatted(i)).getContentAsByteArray();
      service.insert(samples[i - 1], photo, true, ownerId);
    }
  }
}
