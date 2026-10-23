package br.com.lifeflow.account.dto;

import br.com.lifeflow.account.AccountType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record AccountRequest(
        @NotBlank(message = "Informe o nome da conta.") @Size(max = 80, message = "O nome deve ter no máximo 80 caracteres.") String name,
        @NotNull(message = "Informe o tipo da conta.") AccountType type,
        @Size(max = 80, message = "A instituição deve ter no máximo 80 caracteres.") String institution,
        @NotNull(message = "Informe o saldo inicial.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal openingBalance,
        @NotNull(message = "Informe a data do saldo inicial.") LocalDate openingDate) {
}
