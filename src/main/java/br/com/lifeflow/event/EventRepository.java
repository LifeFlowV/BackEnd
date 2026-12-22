package br.com.lifeflow.event;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, UUID> {
    Optional<Event> findByIdAndUserId(UUID id, UUID userId);
    List<Event> findByUserId(UUID userId);

    /** Trava o evento durante alterações do planejamento de custos. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id and e.userId = :userId")
    Optional<Event> lockByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
    List<Event> findByUserIdAndEventDateBetween(UUID userId, LocalDate from, LocalDate to);

    @Query("select count(e) > 0 from Event e where e.userId = :userId and e.categoryId in :ids")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
