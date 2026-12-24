package br.com.lifeflow.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmSignupRequest(
        @NotBlank(message = "Link incompleto. Abra o link do e-mail novamente.") @Size(max = 200, message = "Link inválido.") String token,
        @NotBlank(message = "Informe sua senha.") @Size(max = 72, message = "A senha deve ter no máximo 72 caracteres.") @MaxUtf8Bytes String password) {
}
