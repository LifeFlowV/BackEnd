package br.com.lifeflow.tag;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "tag")
public class Tag extends UserOwnedEntity {

    @Column(nullable = false, length = 40)
    private String name;

    @Column(length = 7)
    private String color;

    protected Tag() { }

    public Tag(UUID userId, String name, String color) {
        super(userId);
        update(name, color);
    }

    public void update(String name, String color) {
        this.name = name;
        this.color = color;
    }

    public String getName() { return name; }
    public String getColor() { return color; }
}
