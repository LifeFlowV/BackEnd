package br.com.lifeflow.paymentmethod.dto;

import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PaymentMethodRequest(
        @NotBlank(message = "Informe o nome da forma de pagamento.") @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres.") String name,
        @NotNull(message = "Informe o tipo.") PaymentMethodKind kind) {
}
