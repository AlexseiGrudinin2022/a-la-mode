package ru.lookbook.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.lookbook.entity.PhotoImport;

/** Очередь переноса фото старых установок. */
public interface PhotoImportRepository extends JpaRepository<PhotoImport, UUID> {
  /** Загружает только идентификаторы для последовательного переноса больших файлов. */
  @Query("select i.photoId from PhotoImport i")
  List<UUID> pendingIds();
}
