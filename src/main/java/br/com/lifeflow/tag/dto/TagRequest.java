package br.com.lifeflow.tag.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TagRequest(
        @NotBlank(message = "Informe o nome da etiqueta.") @Size(max = 40, message = "O nome deve ter no máximo 40 caracteres.") String name,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Use uma cor no formato #RRGGBB.") String color) {
}
