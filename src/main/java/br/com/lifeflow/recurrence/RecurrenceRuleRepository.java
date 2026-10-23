package br.com.lifeflow.recurrence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurrenceRuleRepository extends JpaRepository<RecurrenceRule, UUID> {
    Optional<RecurrenceRule> findByIdAndUserId(UUID id, UUID userId);
}
