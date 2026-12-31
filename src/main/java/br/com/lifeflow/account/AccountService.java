package br.com.lifeflow.account;

import br.com.lifeflow.account.dto.AccountRequest;
import br.com.lifeflow.account.dto.AccountResponse;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.TransactionStatus;
import java.text.Collator;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final UUID NIL = new UUID(0L, 0L);
    private static final Collator PT_BR = Collator.getInstance(Locale.forLanguageTag("pt-BR"));

    private final AccountRepository accounts;
    private final AccountBalanceService balances;
    private final FinancialTransactionRepository transactions;

    public AccountService(AccountRepository accounts, AccountBalanceService balances, FinancialTransactionRepository transactions) {
        this.accounts = accounts;
        this.balances = balances;
        this.transactions = transactions;
    }

    private AccountResponse toResponse(Account a) {
        return AccountResponse.from(a, balances.current(a), balances.projected(a));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> list(UUID userId, boolean includeArchived) {
        return accounts.findByUserId(userId).stream()
                .filter(a -> includeArchived || !a.isArchived())
                .sorted(Comparator.comparing(Account::isArchived).thenComparing(Account::getName, PT_BR))
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse get(UUID userId, UUID id) {
        return toResponse(find(userId, id));
    }

    @Transactional
    public AccountResponse create(UUID userId, AccountRequest request) {
        String name = request.name().trim();
        assertNameFree(userId, name, NIL);
        Account account = new Account(userId, name, request.type(), clean(request.institution()),
                MoneyRules.round(request.openingBalance()), request.openingDate());
        return toResponse(accounts.saveAndFlush(account));
    }

    @Transactional
    public AccountResponse update(UUID userId, UUID id, AccountRequest request) {
        Account account = find(userId, id);
        String name = request.name().trim();
        assertNameFree(userId, name, id);
        assertNothingLeftBehind(account, request.openingDate());
        account.update(name, request.type(), clean(request.institution()),
                MoneyRules.round(request.openingBalance()), request.openingDate());
        return toResponse(accounts.saveAndFlush(account));
    }

    @Transactional
    public AccountResponse setArchived(UUID userId, UUID id, boolean archived) {
        Account account = find(userId, id);
        account.setArchived(archived);
        return toResponse(accounts.saveAndFlush(account));
    }

    /**
     * O saldo só soma o que foi pago a partir da data do saldo inicial. Adiantar essa data deixaria pagamentos de fora
     * do saldo sem aviso, enquanto eles continuariam nos relatórios.
     */
    private void assertNothingLeftBehind(Account account, LocalDate newDate) {
        if (!newDate.isAfter(account.getOpeningDate())) return;
        LocalDate first = transactions.firstSettledLeftBehind(account.getId(), TransactionStatus.SETTLED, account.getOpeningDate(), newDate);
        if (first != null) {
            throw new BusinessRuleException("Há lançamentos pagos a partir de " + first.format(BR_DATE)
                    + ", que sairiam do saldo. Escolha uma data até esse dia.", "openingDate");
        }
    }

    private Account find(UUID userId, UUID id) {
        return accounts.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
    }

    private void assertNameFree(UUID userId, String name, UUID excludeId) {
        if (accounts.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, excludeId)) {
            throw new ConflictException("Já existe uma conta com este nome.", "name");
        }
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
