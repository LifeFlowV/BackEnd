package br.com.lifeflow.eventplan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventReserveEntryRepository extends JpaRepository<EventReserveEntry, UUID> {
    List<EventReserveEntry> findByUserIdAndEventIdOrderByEntryDateAscCreatedAtAsc(UUID userId, UUID eventId);
    List<EventReserveEntry> findByUserId(UUID userId);
    Optional<EventReserveEntry> findByIdAndUserIdAndEventId(UUID id, UUID userId, UUID eventId);
    List<EventReserveEntry> findByUserIdAndEventId(UUID userId, UUID eventId);
}
