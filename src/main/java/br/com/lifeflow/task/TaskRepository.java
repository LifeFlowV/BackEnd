package br.com.lifeflow.task;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, UUID> {
    Optional<Task> findByIdAndUserId(UUID id, UUID userId);
    List<Task> findByUserIdAndParentTaskIdIsNull(UUID userId);
    List<Task> findByUserIdAndParentTaskId(UUID userId, UUID parentTaskId);
    List<Task> findByUserIdAndParentTaskIdIn(UUID userId, Collection<UUID> parentIds);
    List<Task> findByUserIdAndStatusAndCompletedAtBetween(UUID userId, TaskStatus status, Instant from, Instant to);

    @Query("select count(t) > 0 from Task t where t.userId = :userId and t.categoryId in :ids")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
