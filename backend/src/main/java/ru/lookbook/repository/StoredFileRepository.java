package ru.lookbook.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.lookbook.entity.StoredFile;

/** Реестр файлов пользователей. Метаданные хранятся отдельно от содержимого MinIO. */
public interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {}
