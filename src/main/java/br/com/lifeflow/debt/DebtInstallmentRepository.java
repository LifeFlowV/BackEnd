package br.com.lifeflow.debt;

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

public interface DebtInstallmentRepository extends JpaRepository<DebtInstallmentEntity, UUID> {
    List<DebtInstallmentEntity> findByDebtIdOrderByNumberAsc(UUID debtId);
    List<DebtInstallmentEntity> findByDebtIdIn(Collection<UUID> debtIds);
    List<DebtInstallmentEntity> findByUserId(UUID userId);
    List<DebtInstallmentEntity> findByUserIdAndDueDateBetween(UUID userId, LocalDate from, LocalDate to);
    Optional<DebtInstallmentEntity> findByIdAndUserId(UUID id, UUID userId);

    /** Bloqueia a parcela durante o pagamento: pagamentos simultâneos são serializados e não pagam a mais. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from DebtInstallmentEntity i where i.id = :id and i.userId = :userId")
    Optional<DebtInstallmentEntity> findForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);
}
