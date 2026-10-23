package br.com.lifeflow.card;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CardInstallmentRepository extends JpaRepository<CardInstallment, UUID> {
    List<CardInstallment> findByInvoiceId(UUID invoiceId);
    List<CardInstallment> findByInvoiceIdIn(Collection<UUID> invoiceIds);
    List<CardInstallment> findByPurchaseIdOrderByNumberAsc(UUID purchaseId);
    List<CardInstallment> findByPurchaseIdIn(Collection<UUID> purchaseIds);
    List<CardInstallment> findByUserId(UUID userId);
    long countByInvoiceId(UUID invoiceId);
}
