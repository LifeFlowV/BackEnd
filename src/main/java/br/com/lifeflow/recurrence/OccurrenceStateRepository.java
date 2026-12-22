package br.com.lifeflow.recurrence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OccurrenceStateRepository extends JpaRepository<OccurrenceState, UUID> {
    Optional<OccurrenceState> findByItemTypeAndItemIdAndOccurrenceDate(String itemType, UUID itemId, LocalDate occurrenceDate);
    List<OccurrenceState> findByUserIdAndItemTypeAndOccurrenceDateBetween(UUID userId, String itemType, LocalDate from, LocalDate to);
    List<OccurrenceState> findByUserIdAndItemTypeAndStatusAndCompletedAtBetween(UUID userId, String itemType, String status, Instant from, Instant to);
    List<OccurrenceState> findByUserId(UUID userId);
    List<OccurrenceState> findByItemTypeAndItemId(String itemType, UUID itemId);
    void deleteByItemTypeAndItemId(String itemType, UUID itemId);
}
