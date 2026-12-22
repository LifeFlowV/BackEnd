package br.com.lifeflow.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Informe seu e-mail.") @Size(max = 254, message = "E-mail muito longo.") String email,
        @NotBlank(message = "Informe sua senha.") @Size(max = 200, message = "Senha muito longa.") String password) {
}
