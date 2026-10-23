package br.com.lifeflow.category;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "category")
public class Category extends UserOwnedEntity {

    @Column(name = "parent_id", updatable = false)
    private UUID parentId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CategoryType type;

    @Column(length = 7)
    private String color;

    @Column(length = 40)
    private String icon;

    @Column(nullable = false)
    private boolean active = true;

    protected Category() { }

    public Category(UUID userId, UUID parentId, String name, String description, CategoryType type, String color, String icon) {
        super(userId);
        this.parentId = parentId;
        this.type = type;
        update(name, description, color, icon);
    }

    public void update(String name, String description, String color, String icon) {
        this.name = name;
        this.description = description;
        this.color = color;
        this.icon = icon;
    }

    public UUID getParentId() { return parentId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public CategoryType getType() { return type; }
    public void setType(CategoryType type) { this.type = type; }
    public String getColor() { return color; }
    public String getIcon() { return icon; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
