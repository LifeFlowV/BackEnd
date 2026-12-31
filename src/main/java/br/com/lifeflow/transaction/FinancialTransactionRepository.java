package br.com.lifeflow.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialTransactionRepository extends JpaRepository<FinancialTransaction, UUID>, JpaSpecificationExecutor<FinancialTransaction> {

    Optional<FinancialTransaction> findByIdAndUserId(UUID id, UUID userId);

    List<FinancialTransaction> findByUserIdAndTransferGroupId(UUID userId, UUID transferGroupId);

    /** Bloqueia as duas pontas sempre na mesma ordem: estornos simultâneos, um por cada ponta, esperam em vez de travar. */
    @Query(value = "select id from financial_transaction where user_id = :userId and transfer_group_id = :group order by id for update",
            nativeQuery = true)
    List<UUID> lockTransferGroup(@Param("userId") UUID userId, @Param("group") UUID group);

    boolean existsBySourceTypeAndSourceIdAndSourceRef(SourceType sourceType, UUID sourceId, LocalDate sourceRef);

    /** Libera a data de uma conta recorrente cujo pagamento foi estornado, para ela voltar a ficar em aberto. */
    @Modifying
    @Query("update FinancialTransaction t set t.sourceRef = null where t.id = :id")
    void releaseOccurrence(@Param("id") UUID id);

    List<FinancialTransaction> findByUserIdAndSourceTypeAndSourceId(UUID userId, SourceType sourceType, UUID sourceId);

    /** Fluxo líquido liquidado (entradas - saídas) de uma conta em [from, to], pela data de liquidação. Nulo se não há movimentos. */
    @Query("select sum(case when t.type in :credits then t.amount else -t.amount end) from FinancialTransaction t "
            + "where t.accountId = :accountId and t.status = :status and t.settledDate >= :from and t.settledDate <= :to")
    BigDecimal settledNetFlow(@Param("accountId") UUID accountId, @Param("credits") Collection<TransactionType> credits,
                              @Param("status") TransactionStatus status, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /**
     * Data do primeiro pagamento que sairia do saldo se o saldo inicial passasse de {@code from} para {@code to}. Um par
     * estornado que fica inteiro antes de {@code to} não muda o saldo e não conta.
     */
    @Query("select min(t.settledDate) from FinancialTransaction t where t.accountId = :accountId and t.status = :status "
            + "and t.settledDate >= :from and t.settledDate < :to and t.reversalOfId is null "
            + "and (t.reversed = false or not exists (select c.id from FinancialTransaction c where c.reversalOfId = t.id and c.settledDate < :to))")
    LocalDate firstSettledLeftBehind(@Param("accountId") UUID accountId, @Param("status") TransactionStatus status,
                                     @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Fluxo líquido previsto (planejado) de uma conta, pela data de vencimento. */
    @Query("select sum(case when t.type in :credits then t.amount else -t.amount end) from FinancialTransaction t "
            + "where t.accountId = :accountId and t.status = :status and t.dueDate >= :from and t.dueDate <= :to")
    BigDecimal plannedNetFlow(@Param("accountId") UUID accountId, @Param("credits") Collection<TransactionType> credits,
                              @Param("status") TransactionStatus status, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select count(t) > 0 from FinancialTransaction t where t.userId = :userId and t.categoryId in :categoryIds")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("categoryIds") Collection<UUID> categoryIds);

    boolean existsByUserIdAndAccountId(UUID userId, UUID accountId);

    List<FinancialTransaction> findByUserIdAndStatusAndDueDateBetween(UUID userId, TransactionStatus status, LocalDate from, LocalDate to);

    List<FinancialTransaction> findByUserIdAndSourceTypeAndSourceRefBetween(UUID userId, SourceType sourceType, LocalDate from, LocalDate to);

    /** Quais destas linhas de extrato já viraram (ou confirmaram) uma transação da conta. */
    @Query("select t.importRef from FinancialTransaction t where t.userId = :userId and t.accountId = :accountId and t.importRef in :refs")
    List<String> findImportRefs(@Param("userId") UUID userId, @Param("accountId") UUID accountId, @Param("refs") Collection<String> refs);

    /** Lançamentos da conta no período que podem corresponder a linhas de um extrato (sem cancelados nem estornos). */
    @Query("select t from FinancialTransaction t where t.userId = :userId and t.accountId = :accountId "
            + "and t.status <> br.com.lifeflow.transaction.TransactionStatus.CANCELED and t.reversed = false and t.reversalOfId is null "
            + "and (t.competenceDate between :from and :to or t.settledDate between :from and :to or t.dueDate between :from and :to)")
    List<FinancialTransaction> findForStatement(@Param("userId") UUID userId, @Param("accountId") UUID accountId,
                                                @Param("from") LocalDate from, @Param("to") LocalDate to);

    List<FinancialTransaction> findTop2000ByUserIdAndCategoryIdIsNotNullOrderByCompetenceDateDesc(UUID userId);
}
