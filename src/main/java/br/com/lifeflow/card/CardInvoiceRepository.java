package br.com.lifeflow.card;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardInvoiceRepository extends JpaRepository<CardInvoice, UUID> {
    Optional<CardInvoice> findByIdAndUserId(UUID id, UUID userId);
    Optional<CardInvoice> findByCardIdAndClosingDate(UUID cardId, LocalDate closingDate);
    List<CardInvoice> findByUserIdAndCardId(UUID userId, UUID cardId);
    List<CardInvoice> findByUserIdAndDueDateBetween(UUID userId, LocalDate from, LocalDate to);
    List<CardInvoice> findByUserId(UUID userId);

    /** Bloqueia a fatura durante o pagamento: pagamentos simultâneos são serializados (sem pagar a mais). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from CardInvoice i where i.id = :id and i.userId = :userId")
    Optional<CardInvoice> findForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);

    /** Só o cartão da fatura, sem carregar a fatura antes do bloqueio. */
    @Query("select i.cardId from CardInvoice i where i.id = :id and i.userId = :userId")
    Optional<UUID> findCardId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select i from CardInvoice i where i.id in :ids")
    List<CardInvoice> findAllByIdIn(@Param("ids") Collection<UUID> ids);
}
