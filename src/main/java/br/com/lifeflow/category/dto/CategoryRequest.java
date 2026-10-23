package br.com.lifeflow.category.dto;

import br.com.lifeflow.category.CategoryType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Criação: {@code parentId} opcional; sem pai, {@code type} é obrigatório. Subcategoria herda o tipo do pai.
 * Edição: {@code parentId} é ignorado (uma categoria não muda de pai).
 */
public record CategoryRequest(
        @NotBlank(message = "Informe o nome da categoria.") @Size(max = 80, message = "O nome deve ter no máximo 80 caracteres.") String name,
        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres.") String description,
        CategoryType type,
        UUID parentId,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Use uma cor no formato #RRGGBB.") String color,
        @Pattern(regexp = "^[a-z0-9-]{1,40}$", message = "Ícone inválido.") String icon) {
}
