package br.com.lifeflow.category.dto;

import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryType;
import java.util.List;
import java.util.UUID;

public record CategoryResponse(UUID id, String name, String description, CategoryType type, UUID parentId,
                               String color, String icon, boolean active, List<CategoryResponse> children) {

    public static CategoryResponse of(Category c, List<CategoryResponse> children) {
        return new CategoryResponse(c.getId(), c.getName(), c.getDescription(), c.getType(), c.getParentId(),
                c.getColor(), c.getIcon(), c.isActive(), children);
    }

    public static CategoryResponse leaf(Category c) {
        return of(c, List.of());
    }
}
