package br.com.lifeflow.recurrence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurrenceExceptionRepository extends JpaRepository<RecurrenceException, UUID> {
    List<RecurrenceException> findByRuleId(UUID ruleId);
    boolean existsByRuleIdAndOccurrenceDate(UUID ruleId, LocalDate occurrenceDate);
}
