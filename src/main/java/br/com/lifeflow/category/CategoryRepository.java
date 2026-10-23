package br.com.lifeflow.category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    List<Category> findByUserId(UUID userId);
    List<Category> findByUserIdAndParentId(UUID userId, UUID parentId);
    Optional<Category> findByIdAndUserId(UUID id, UUID userId);

    Optional<Category> findByUserIdAndParentIdIsNullAndNameIgnoreCase(UUID userId, String name);
    boolean existsByUserIdAndParentIdAndNameIgnoreCase(UUID userId, UUID parentId, String name);

    boolean existsByUserIdAndParentIdIsNullAndNameIgnoreCaseAndIdNot(UUID userId, String name, UUID id);
    boolean existsByUserIdAndParentIdAndNameIgnoreCaseAndIdNot(UUID userId, UUID parentId, String name, UUID id);
}
