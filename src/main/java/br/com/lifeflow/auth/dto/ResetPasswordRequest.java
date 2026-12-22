package br.com.lifeflow.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "Link de redefinição inválido.") @Size(max = 200, message = "Link de redefinição inválido.") String token,
        @NotBlank(message = "Informe a nova senha.") @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres.")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).*$", message = "A senha deve ter ao menos uma letra e um número.") @MaxUtf8Bytes String newPassword) {
}
