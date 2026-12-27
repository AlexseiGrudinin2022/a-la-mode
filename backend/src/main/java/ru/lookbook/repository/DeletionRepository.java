package ru.lookbook.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.lookbook.entity.PendingDeletion;

/** Хранит незавершённую очистку объектов MinIO между запусками приложения. */
public interface DeletionRepository extends JpaRepository<PendingDeletion, Long> {}
