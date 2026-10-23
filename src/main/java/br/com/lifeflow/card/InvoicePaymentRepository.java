package br.com.lifeflow.card;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoicePaymentRepository extends JpaRepository<InvoicePayment, UUID> {
    List<InvoicePayment> findByInvoiceIdIn(Collection<UUID> invoiceIds);
    List<InvoicePayment> findByInvoiceId(UUID invoiceId);
    List<InvoicePayment> findByUserId(UUID userId);
    boolean existsByInvoiceIdIn(Collection<UUID> invoiceIds);
}
