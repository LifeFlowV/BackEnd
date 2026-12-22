package br.com.lifeflow.eventplan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventCostItemRepository extends JpaRepository<EventCostItem, UUID> {
    List<EventCostItem> findByUserIdAndEventIdOrderByCreatedAtAsc(UUID userId, UUID eventId);
    List<EventCostItem> findByUserIdOrderByCreatedAtAsc(UUID userId);
    Optional<EventCostItem> findByIdAndUserIdAndEventId(UUID id, UUID userId, UUID eventId);
    List<EventCostItem> findByUserIdAndTransactionId(UUID userId, UUID transactionId);
    boolean existsByCardPurchaseId(UUID cardPurchaseId);
}
