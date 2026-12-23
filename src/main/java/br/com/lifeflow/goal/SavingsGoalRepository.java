package br.com.lifeflow.goal;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavingsGoalRepository extends JpaRepository<SavingsGoal, UUID> {
    List<SavingsGoal> findByUserIdOrderByCreatedAtAsc(UUID userId);

    /** Serializa guardar e retirar: duas retiradas ao mesmo tempo não deixam o total negativo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from SavingsGoal g where g.id = :id and g.userId = :userId")
    Optional<SavingsGoal> lockByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
}
