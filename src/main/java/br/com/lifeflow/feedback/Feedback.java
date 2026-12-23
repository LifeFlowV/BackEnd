package br.com.lifeflow.feedback;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** O que a pessoa achou do app, com as palavras dela. */
@Entity
@Table(name = "feedback")
public class Feedback extends UserOwnedEntity {

    @Column(nullable = false, updatable = false, length = 2000) private String message;
    @Column(updatable = false, length = 200) private String page;

    protected Feedback() { }

    public Feedback(UUID userId, String message, String page) {
        super(userId);
        this.message = message;
        this.page = page;
    }
}
