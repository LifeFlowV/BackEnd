package br.com.lifeflow.card;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CreditCardRepository extends JpaRepository<CreditCard, UUID> {
    List<CreditCard> findByUserId(UUID userId);
    Optional<CreditCard> findByIdAndUserId(UUID id, UUID userId);
    boolean existsByUserIdAndNameIgnoreCaseAndIdNot(UUID userId, String name, UUID id);

    /**
     * Bloqueia o cartão enquanto se mexe nas faturas dele (compra, exclusão de compra e pagamento). Sem isso, compras
     * simultâneas disputavam a criação da mesma fatura e uma compra podia cair numa fatura quitada no mesmo instante.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditCard c where c.id = :id and c.userId = :userId")
    Optional<CreditCard> findForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);
}
