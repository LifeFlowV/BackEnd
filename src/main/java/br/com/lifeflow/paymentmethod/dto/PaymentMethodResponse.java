package br.com.lifeflow.paymentmethod.dto;

import br.com.lifeflow.paymentmethod.PaymentMethod;
import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import java.util.UUID;

public record PaymentMethodResponse(UUID id, String name, PaymentMethodKind kind, boolean active) {
    public static PaymentMethodResponse from(PaymentMethod m) {
        return new PaymentMethodResponse(m.getId(), m.getName(), m.getKind(), m.isActive());
    }
}
