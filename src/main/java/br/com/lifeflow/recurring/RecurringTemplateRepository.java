package br.com.lifeflow.recurring;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecurringTemplateRepository extends JpaRepository<RecurringTemplate, UUID> {
    List<RecurringTemplate> findByUserId(UUID userId);
    Optional<RecurringTemplate> findByIdAndUserId(UUID id, UUID userId);

    @Query("select count(r) > 0 from RecurringTemplate r where r.userId = :userId and r.categoryId in :ids")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
