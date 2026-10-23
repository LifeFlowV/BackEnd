package br.com.lifeflow.paymentmethod;

import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.paymentmethod.dto.PaymentMethodRequest;
import br.com.lifeflow.paymentmethod.dto.PaymentMethodResponse;
import java.text.Collator;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Formas de pagamento são dados do usuário (extensíveis), não um enum fixo: ver requisito de extensibilidade. */
@Service
public class PaymentMethodService {

    private static final UUID NIL = new UUID(0L, 0L);
    private static final Collator PT_BR = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
    private static final Map<String, PaymentMethodKind> DEFAULTS = new LinkedHashMap<>();
    static {
        DEFAULTS.put("Dinheiro", PaymentMethodKind.CASH);
        DEFAULTS.put("PIX", PaymentMethodKind.PIX);
        DEFAULTS.put("Cartão de débito", PaymentMethodKind.DEBIT_CARD);
        DEFAULTS.put("Cartão de crédito", PaymentMethodKind.CREDIT_CARD);
        DEFAULTS.put("Boleto", PaymentMethodKind.BOLETO);
        DEFAULTS.put("Transferência bancária", PaymentMethodKind.BANK_TRANSFER);
        DEFAULTS.put("Débito automático", PaymentMethodKind.AUTO_DEBIT);
        DEFAULTS.put("Carteira digital", PaymentMethodKind.DIGITAL_WALLET);
    }

    private final PaymentMethodRepository methods;

    public PaymentMethodService(PaymentMethodRepository methods) {
        this.methods = methods;
    }

    @Transactional
    public List<PaymentMethodResponse> list(UUID userId, boolean includeInactive) {
        ensureDefaults(userId);
        return methods.findByUserId(userId).stream()
                .filter(m -> includeInactive || m.isActive())
                .sorted(Comparator.comparing(PaymentMethod::getName, PT_BR))
                .map(PaymentMethodResponse::from).toList();
    }

    /** Idempotente: cria só as formas padrão que faltam (por nome). */
    @Transactional
    public void ensureDefaults(UUID userId) {
        DEFAULTS.forEach((name, kind) -> {
            if (!methods.existsByUserIdAndNameIgnoreCase(userId, name)) {
                methods.save(new PaymentMethod(userId, name, kind));
            }
        });
        methods.flush();
    }

    @Transactional
    public PaymentMethodResponse create(UUID userId, PaymentMethodRequest request) {
        String name = request.name().trim();
        assertNameFree(userId, name, NIL);
        return PaymentMethodResponse.from(methods.saveAndFlush(new PaymentMethod(userId, name, request.kind())));
    }

    @Transactional
    public PaymentMethodResponse update(UUID userId, UUID id, PaymentMethodRequest request) {
        PaymentMethod method = find(userId, id);
        String name = request.name().trim();
        assertNameFree(userId, name, id);
        method.update(name, request.kind());
        return PaymentMethodResponse.from(methods.saveAndFlush(method));
    }

    @Transactional
    public PaymentMethodResponse setActive(UUID userId, UUID id, boolean active) {
        PaymentMethod method = find(userId, id);
        method.setActive(active);
        return PaymentMethodResponse.from(methods.saveAndFlush(method));
    }

    public PaymentMethod find(UUID userId, UUID id) {
        return methods.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Forma de pagamento não encontrada."));
    }

    private void assertNameFree(UUID userId, String name, UUID excludeId) {
        if (methods.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, excludeId)) {
            throw new ConflictException("Já existe uma forma de pagamento com este nome.", "name");
        }
    }
}
