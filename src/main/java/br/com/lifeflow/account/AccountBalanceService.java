package br.com.lifeflow.account;

import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.TransactionStatus;
import br.com.lifeflow.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Saldo (ADR-009): saldo inicial + movimentações LIQUIDADAS a partir da data do saldo inicial, até hoje.
 * Saldo previsto: saldo atual + movimentações PLANEJADAS com vencimento até o fim do mês corrente (inclui atrasadas).
 * Nunca é armazenado.
 */
@Service
public class AccountBalanceService {

    private static final Set<TransactionType> CREDITS = EnumSet.of(TransactionType.INCOME, TransactionType.TRANSFER_IN);
    private static final LocalDate EPOCH = LocalDate.of(1900, 1, 1);

    private final FinancialTransactionRepository transactions;
    private final Clock clock;

    public AccountBalanceService(FinancialTransactionRepository transactions, Clock clock) {
        this.transactions = transactions;
        this.clock = clock;
    }

    public BigDecimal current(Account account) {
        return current(account, LocalDate.now(clock));
    }

    public BigDecimal current(Account account, LocalDate asOf) {
        BigDecimal flow = transactions.settledNetFlow(account.getId(), CREDITS, TransactionStatus.SETTLED, account.getOpeningDate(), asOf);
        return account.getOpeningBalance().add(flow == null ? BigDecimal.ZERO : flow);
    }

    public BigDecimal projected(Account account) {
        LocalDate endOfMonth = YearMonth.from(LocalDate.now(clock)).atEndOfMonth();
        BigDecimal planned = transactions.plannedNetFlow(account.getId(), CREDITS, TransactionStatus.PLANNED, EPOCH, endOfMonth);
        return current(account).add(planned == null ? BigDecimal.ZERO : planned);
    }
}
