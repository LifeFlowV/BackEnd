package br.com.lifeflow.debt;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DebtPaymentRepository extends JpaRepository<DebtPayment, UUID> {
    List<DebtPayment> findByInstallmentId(UUID installmentId);
    List<DebtPayment> findByInstallmentIdIn(Collection<UUID> installmentIds);
    List<DebtPayment> findByUserId(UUID userId);
    boolean existsByInstallmentIdIn(Collection<UUID> installmentIds);
}
