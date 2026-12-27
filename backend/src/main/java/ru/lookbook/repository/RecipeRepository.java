package ru.lookbook.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.lookbook.entity.RecipeIndex;

/** Отбирает сценарии строго в пределах одного владельца. */
public interface RecipeRepository extends JpaRepository<RecipeIndex, Long> {
  @EntityGraph(attributePaths = "file")
  Optional<RecipeIndex> findByOwnerIdAndVersionAndFingerprint(
      long ownerId, int version, String fingerprint);

  @EntityGraph(attributePaths = "file")
  List<RecipeIndex> findByOwnerIdAndVersionAndSilhouetteIsNotNull(long ownerId, int version);

  @EntityGraph(attributePaths = "file")
  List<RecipeIndex> findByOwnerIdOrderByIdDesc(long ownerId);
}
