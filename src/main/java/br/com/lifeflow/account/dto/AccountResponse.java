package br.com.lifeflow.account.dto;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** {@code currentBalance}: saldo liquidado até hoje. {@code projectedBalance}: inclui o previsto até o fim do mês. */
public record AccountResponse(UUID id, String name, AccountType type, String institution, BigDecimal openingBalance,
                              LocalDate openingDate, boolean archived, BigDecimal currentBalance, BigDecimal projectedBalance,
                              Instant createdAt, Instant updatedAt) {
    public static AccountResponse from(Account a, BigDecimal currentBalance, BigDecimal projectedBalance) {
        return new AccountResponse(a.getId(), a.getName(), a.getType(), a.getInstitution(), a.getOpeningBalance(),
                a.getOpeningDate(), a.isArchived(), currentBalance, projectedBalance, a.getCreatedAt(), a.getUpdatedAt());
    }
}
