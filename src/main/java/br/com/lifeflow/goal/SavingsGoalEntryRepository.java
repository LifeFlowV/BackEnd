package br.com.lifeflow.goal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavingsGoalEntryRepository extends JpaRepository<SavingsGoalEntry, UUID> {
    List<SavingsGoalEntry> findByUserIdOrderByEntryDateAscCreatedAtAsc(UUID userId);
    List<SavingsGoalEntry> findByUserIdAndGoalIdOrderByEntryDateAscCreatedAtAsc(UUID userId, UUID goalId);
    Optional<SavingsGoalEntry> findByIdAndUserIdAndGoalId(UUID id, UUID userId, UUID goalId);

    /** Total guardado em todas as metas da pessoa. */
    @Query("select coalesce(sum(e.amount), 0) from SavingsGoalEntry e where e.userId = :userId")
    BigDecimal totalSaved(@Param("userId") UUID userId);
}
