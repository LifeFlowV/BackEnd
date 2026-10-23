package br.com.lifeflow.paymentmethod;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "payment_method")
public class PaymentMethod extends UserOwnedEntity {

    @Column(nullable = false, length = 60)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethodKind kind;

    @Column(nullable = false)
    private boolean active = true;

    protected PaymentMethod() { }

    public PaymentMethod(UUID userId, String name, PaymentMethodKind kind) {
        super(userId);
        this.name = name;
        this.kind = kind;
    }

    public void update(String name, PaymentMethodKind kind) {
        this.name = name;
        this.kind = kind;
    }

    public String getName() { return name; }
    public PaymentMethodKind getKind() { return kind; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
