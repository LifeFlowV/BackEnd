package br.com.lifeflow.budget;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthlyBudgetRepository extends JpaRepository<MonthlyBudget, UUID> {
    List<MonthlyBudget> findByUserIdAndMonth(UUID userId, String month);
    Optional<MonthlyBudget> findByUserIdAndMonthAndCategoryId(UUID userId, String month, UUID categoryId);
    Optional<MonthlyBudget> findByIdAndUserId(UUID id, UUID userId);

    interface CategorySpend {
        UUID getCategoryId();
        BigDecimal getAmount();
    }

    @Query(value = "select category_id as \"categoryId\", sum(amount) as \"amount\" from financial_transaction "
            + "where user_id = :userId and type = 'EXPENSE' and status = 'SETTLED' "
            + "and reversed = false and reversal_of_id is null and (source_type is null or source_type <> 'INVOICE_PAYMENT') "
            + "and settled_date >= cast(:fromDate as date) and settled_date < cast(:toDate as date) "
            + "and category_id is not null group by category_id", nativeQuery = true)
    List<CategorySpend> settledExpenses(@Param("userId") UUID userId, @Param("fromDate") String fromDate,
                                        @Param("toDate") String toDate);

    @Query(value = "select p.category_id as \"categoryId\", sum(i.amount) as \"amount\" from card_installment i "
            + "join card_invoice inv on inv.id = i.invoice_id join card_purchase p on p.id = i.purchase_id "
            + "where i.user_id = :userId and inv.due_date >= cast(:fromDate as date) and inv.due_date < cast(:toDate as date) "
            + "and p.category_id is not null group by p.category_id", nativeQuery = true)
    List<CategorySpend> cardExpenses(@Param("userId") UUID userId, @Param("fromDate") String fromDate,
                                     @Param("toDate") String toDate);
}
