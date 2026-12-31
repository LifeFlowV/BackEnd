package br.com.lifeflow.card;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.card.domain.InstallmentPlanner;
import br.com.lifeflow.card.domain.InvoiceStatus;
import br.com.lifeflow.card.dto.CardDtos.*;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.transaction.FinancialTransaction;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.SourceType;
import br.com.lifeflow.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cartões (ADR-003): a compra é a obrigação total; as parcelas caem nas faturas pelas datas de fechamento/vencimento.
 * O pagamento da fatura é uma saída de caixa (transação com origem INVOICE_PAYMENT) e não é recontado como despesa.
 * Limite comprometido = soma do que falta pagar nas faturas (abertas, fechadas e futuras).
 */
@Service
public class CardService {

    private static final UUID NIL = new UUID(0L, 0L);
    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final CreditCardRepository cards;
    private final CardInvoiceRepository invoices;
    private final CardPurchaseRepository purchases;
    private final CardInstallmentRepository installments;
    private final InvoicePaymentRepository payments;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final FinancialTransactionRepository txs;
    private final Clock clock;

    public CardService(CreditCardRepository cards, CardInvoiceRepository invoices, CardPurchaseRepository purchases,
                       CardInstallmentRepository installments, InvoicePaymentRepository payments, AccountRepository accounts,
                       CategoryRepository categories, FinancialTransactionRepository txs, Clock clock) {
        this.cards = cards;
        this.invoices = invoices;
        this.purchases = purchases;
        this.installments = installments;
        this.payments = payments;
        this.accounts = accounts;
        this.categories = categories;
        this.txs = txs;
        this.clock = clock;
    }

    // ---------- cartões ----------

    @Transactional(readOnly = true)
    public List<CardResponse> list(UUID userId, boolean includeInactive) {
        Totals totals = loadTotals(userId, invoices.findByUserId(userId));
        return cards.findByUserId(userId).stream()
                .filter(c -> includeInactive || c.isActive())
                .sorted(Comparator.comparing(CreditCard::getName, String.CASE_INSENSITIVE_ORDER))
                .map(c -> toResponse(c, totals)).toList();
    }

    @Transactional(readOnly = true)
    public CardResponse get(UUID userId, UUID id) {
        CreditCard card = requireCard(userId, id);
        return toResponse(card, loadTotals(userId, invoices.findByUserIdAndCardId(userId, id)));
    }

    @Transactional
    public CardResponse create(UUID userId, CardRequest req) {
        requireAccount(userId, req.paymentAccountId());
        String name = req.name().trim();
        assertNameFree(userId, name, NIL);
        CreditCard card = cards.saveAndFlush(new CreditCard(userId, name, clean(req.institution()), clean(req.brand()),
                MoneyRules.round(req.creditLimit()), req.closingDay(), req.dueDay(), req.paymentAccountId(), clean(req.notes())));
        return get(userId, card.getId());
    }

    /** Mudar fechamento/vencimento vale só para compras futuras; faturas já criadas mantêm suas datas. */
    @Transactional
    public CardResponse update(UUID userId, UUID id, CardRequest req) {
        CreditCard card = requireCard(userId, id);
        requireAccount(userId, req.paymentAccountId());
        String name = req.name().trim();
        assertNameFree(userId, name, id);
        card.update(name, clean(req.institution()), clean(req.brand()), MoneyRules.round(req.creditLimit()), req.closingDay(),
                req.dueDay(), req.paymentAccountId(), clean(req.notes()));
        cards.saveAndFlush(card);
        return get(userId, id);
    }

    @Transactional
    public CardResponse setActive(UUID userId, UUID id, boolean active) {
        CreditCard card = requireCard(userId, id);
        card.setActive(active);
        cards.saveAndFlush(card);
        return get(userId, id);
    }

    // ---------- compras ----------

    @Transactional
    public PurchaseResponse createPurchase(UUID userId, PurchaseRequest req) {
        CreditCard card = lockCard(userId, req.cardId());
        if (!card.isActive()) {
            throw new BusinessRuleException("O cartão está inativo.", "cardId");
        }
        UUID categoryId = validExpenseCategory(userId, req.categoryId());
        BigDecimal total = MoneyRules.round(req.totalAmount());
        List<InstallmentPlanner.Slot> slots = InstallmentPlanner.plan(total, req.installments(), req.purchaseDate(), card.getClosingDay(), card.getDueDay());
        if (slots.stream().anyMatch(slot -> slot.amount().signum() <= 0)) {
            throw new BusinessRuleException("Reduza o número de parcelas: cada parcela deve ter ao menos R$ 0,01.", "installments");
        }

        CardPurchase purchase = purchases.saveAndFlush(new CardPurchase(userId, card.getId(), req.description().trim(), total,
                req.installments(), req.purchaseDate(), categoryId, clean(req.notes())));
        for (InstallmentPlanner.Slot slot : slots) {
            CardInvoice invoice = invoices.findByCardIdAndClosingDate(card.getId(), slot.closingDate())
                    .orElseGet(() -> invoices.saveAndFlush(new CardInvoice(userId, card.getId(), slot.closingDate(), slot.dueDate())));
            if (invoice.getPaidDate() != null) {
                // Paga antes de fechar (inclusive no dia do fechamento) ainda recebe compras: volta a ter saldo a pagar.
                if (invoice.getPaidDate().isAfter(invoice.getClosingDate())) {
                    throw new BusinessRuleException("A fatura com vencimento em " + invoice.getDueDate().format(BR_DATE)
                            + " já foi paga e não aceita novas parcelas. Desfaça o pagamento em Transações ou escolha outra data de compra.",
                            "purchaseDate");
                }
                invoice.setPaidDate(null);
                invoices.save(invoice);
            }
            installments.save(new CardInstallment(userId, purchase.getId(), invoice.getId(), slot.number(), slot.amount()));
        }
        installments.flush();
        return purchaseResponse(purchase);
    }

    @Transactional(readOnly = true)
    public List<PurchaseResponse> listPurchases(UUID userId, UUID cardId) {
        requireCard(userId, cardId);
        return purchases.findByUserIdAndCardIdOrderByPurchaseDateDesc(userId, cardId).stream().map(this::purchaseResponse).toList();
    }

    @Transactional
    public PurchaseResponse updatePurchase(UUID userId, UUID id, PurchaseUpdateRequest req) {
        CardPurchase purchase = requirePurchase(userId, id);
        purchase.edit(req.description().trim(), validExpenseCategory(userId, req.categoryId()), clean(req.notes()));
        return purchaseResponse(purchases.saveAndFlush(purchase));
    }

    /**
     * Exclui a compra e suas parcelas, desde que nenhum pagamento tenha coberto a compra: vale para as faturas sem
     * pagamento e para as pagas antes de a compra ser lançada, se o que foi pago couber no que sobra.
     */
    @Transactional
    public void deletePurchase(UUID userId, UUID id) {
        CardPurchase purchase = requirePurchase(userId, id);
        lockCard(userId, purchase.getCardId());
        List<CardInstallment> parts = installments.findByPurchaseIdOrderByNumberAsc(id);
        Set<UUID> invoiceIds = parts.stream().map(CardInstallment::getInvoiceId).collect(Collectors.toSet());
        for (CardInstallment part : parts) {
            List<InvoicePayment> paid = payments.findByInvoiceId(part.getInvoiceId());
            if (paid.isEmpty()) continue;
            BigDecimal rest = installments.findByInvoiceId(part.getInvoiceId()).stream()
                    .filter(i -> !i.getPurchaseId().equals(id)).map(CardInstallment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean paidBefore = paid.stream().allMatch(p -> p.getCreatedAt().isBefore(purchase.getCreatedAt()));
            if (part.getPaidDate() != null || !paidBefore || sum(paid).compareTo(rest) > 0) {
                throw new BusinessRuleException("Não é possível excluir: uma das faturas desta compra já recebeu pagamento. "
                        + "Desfaça o pagamento em Transações e tente de novo.");
            }
        }
        installments.deleteAll(parts);
        installments.flush();
        purchases.delete(purchase);
        for (UUID invoiceId : invoiceIds) {
            if (installments.countByInvoiceId(invoiceId) == 0) invoices.deleteById(invoiceId);
            else refreshPaid(invoices.findByIdAndUserId(invoiceId, userId).orElseThrow());
        }
    }

    // ---------- faturas ----------

    @Transactional(readOnly = true)
    public List<InvoiceSummary> listInvoices(UUID userId, UUID cardId, LocalDate from, LocalDate to) {
        List<CardInvoice> found = cardId != null ? invoices.findByUserIdAndCardId(userId, requireCard(userId, cardId).getId())
                : invoices.findByUserId(userId);
        Totals totals = loadTotals(userId, found);
        Map<UUID, CreditCard> byId = cards.findByUserId(userId).stream().collect(Collectors.toMap(CreditCard::getId, Function.identity()));
        return found.stream()
                .filter(i -> (from == null || !i.getDueDate().isBefore(from)) && (to == null || !i.getDueDate().isAfter(to)))
                .sorted(Comparator.comparing(CardInvoice::getDueDate).reversed())
                .map(i -> summary(i, byId.get(i.getCardId()), totals)).toList();
    }

    @Transactional(readOnly = true)
    public InvoiceDetail invoiceDetail(UUID userId, UUID invoiceId) {
        CardInvoice invoice = invoices.findByIdAndUserId(invoiceId, userId).orElseThrow(() -> new NotFoundException("Fatura não encontrada."));
        return detail(userId, invoice);
    }

    private InvoiceDetail detail(UUID userId, CardInvoice invoice) {
        CreditCard card = requireCard(userId, invoice.getCardId());
        Totals totals = loadTotals(userId, List.of(invoice));
        List<CardInstallment> parts = installments.findByInvoiceId(invoice.getId());
        Map<UUID, CardPurchase> purchaseById = purchases.findAllById(parts.stream().map(CardInstallment::getPurchaseId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(CardPurchase::getId, Function.identity()));
        List<InvoiceLine> lines = parts.stream().map(p -> {
            CardPurchase purchase = purchaseById.get(p.getPurchaseId());
            return new InvoiceLine(p.getId(), purchase.getId(), purchase.getDescription(), p.getNumber(), purchase.getInstallmentsCount(),
                    p.getAmount(), purchase.getPurchaseDate(), p.getPaidDate() != null);
        }).sorted(Comparator.comparing(InvoiceLine::purchaseDate).thenComparing(InvoiceLine::description)).toList();
        List<InvoicePaymentLine> paid = payments.findByInvoiceId(invoice.getId()).stream()
                .map(p -> new InvoicePaymentLine(p.getId(), p.getAccountId(), p.getAmount(), p.getPaidDate()))
                .sorted(Comparator.comparing(InvoicePaymentLine::paidDate)).toList();
        return new InvoiceDetail(summary(invoice, card, totals), lines, paid);
    }

    /** Pagamento total ou parcial. Bloqueia cartão e fatura para que ações simultâneas não paguem a mais. */
    @Transactional
    public InvoiceDetail payInvoice(UUID userId, UUID invoiceId, PayInvoiceRequest req) {
        UUID cardId = invoices.findCardId(invoiceId, userId).orElseThrow(() -> new NotFoundException("Fatura não encontrada."));
        CreditCard card = lockCard(userId, cardId);
        CardInvoice invoice = invoices.findForUpdate(invoiceId, userId).orElseThrow(() -> new NotFoundException("Fatura não encontrada."));
        List<CardInstallment> parts = installments.findByInvoiceId(invoiceId);
        BigDecimal total = parts.stream().map(CardInstallment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal alreadyPaid = payments.findByInvoiceId(invoiceId).stream().map(InvoicePayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = total.subtract(alreadyPaid);
        if (remaining.signum() <= 0) {
            throw new BusinessRuleException("Esta fatura já está quitada.");
        }
        BigDecimal amount = MoneyRules.round(req.amount());
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessRuleException("O valor excede o saldo da fatura (restam " + remaining.toPlainString() + ").", "amount");
        }
        Account account = requireAccount(userId, req.accountId() != null ? req.accountId() : card.getPaymentAccountId());
        if (account.isArchived()) {
            throw new BusinessRuleException("A conta de pagamento está arquivada.", "accountId");
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.paidDate() != null ? req.paidDate() : today;
        if (date.isAfter(today) || date.isBefore(account.getOpeningDate())) {
            throw new BusinessRuleException("A data do pagamento deve estar entre o saldo inicial da conta e hoje.", "paidDate");
        }

        InvoicePayment payment = payments.saveAndFlush(new InvoicePayment(userId, invoiceId, account.getId(), amount, date));
        FinancialTransaction tx = new FinancialTransaction(userId, TransactionType.EXPENSE,
                "Fatura " + card.getName() + " (venc. " + invoice.getDueDate().format(BR_DATE) + ")", amount, date, account.getId());
        tx.settle(date);
        tx.origin(SourceType.INVOICE_PAYMENT, payment.getId(), null);
        txs.saveAndFlush(tx);
        payment.setTransactionId(tx.getId());
        payments.save(payment);

        refreshPaid(invoice);
        invoices.flush();
        return detail(userId, invoice);
    }

    /** Desfaz um pagamento de fatura marcado por engano. Quem chama estorna o lançamento. */
    @Transactional
    public void undoPayment(UUID userId, UUID paymentId) {
        InvoicePayment payment = payments.findById(paymentId).filter(p -> p.getUserId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Pagamento não encontrado."));
        UUID cardId = invoices.findCardId(payment.getInvoiceId(), userId).orElseThrow(() -> new NotFoundException("Fatura não encontrada."));
        lockCard(userId, cardId);
        CardInvoice invoice = invoices.findForUpdate(payment.getInvoiceId(), userId)
                .orElseThrow(() -> new NotFoundException("Fatura não encontrada."));
        payments.delete(payment);
        payments.flush();
        refreshPaid(invoice);
        invoices.flush();
    }

    /** Marca (ou desmarca) a fatura e as parcelas conforme o que os pagamentos cobrem, na ordem em que as parcelas entraram. */
    private void refreshPaid(CardInvoice invoice) {
        List<CardInstallment> parts = installments.findByInvoiceId(invoice.getId()).stream()
                .sorted(Comparator.comparing(CardInstallment::getCreatedAt).thenComparingInt(CardInstallment::getNumber)).toList();
        List<InvoicePayment> paid = payments.findByInvoiceId(invoice.getId());
        BigDecimal covered = sum(paid);
        BigDecimal total = parts.stream().map(CardInstallment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() > 0 && covered.compareTo(total) >= 0) {
            LocalDate last = paid.stream().map(InvoicePayment::getPaidDate).max(Comparator.naturalOrder()).orElseThrow();
            invoice.setPaidDate(last);
            parts.stream().filter(p -> p.getPaidDate() == null).forEach(p -> p.setPaidDate(last));
        } else {
            invoice.setPaidDate(null);
            BigDecimal running = BigDecimal.ZERO;
            for (CardInstallment part : parts) {
                running = running.add(part.getAmount());
                if (running.compareTo(covered) > 0) part.setPaidDate(null);
            }
        }
        invoices.save(invoice);
        installments.saveAll(parts);
    }

    private static BigDecimal sum(List<InvoicePayment> list) {
        return list.stream().map(InvoicePayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ---------- cálculo ----------

    private record Totals(Map<UUID, BigDecimal> total, Map<UUID, BigDecimal> paid, Map<UUID, List<CardInvoice>> byCard) { }

    private Totals loadTotals(UUID userId, List<CardInvoice> invoiceList) {
        Set<UUID> ids = invoiceList.stream().map(CardInvoice::getId).collect(Collectors.toSet());
        Map<UUID, BigDecimal> total = new HashMap<>();
        Map<UUID, BigDecimal> paid = new HashMap<>();
        if (!ids.isEmpty()) {
            installments.findByInvoiceIdIn(ids).forEach(i -> total.merge(i.getInvoiceId(), i.getAmount(), BigDecimal::add));
            payments.findByInvoiceIdIn(ids).forEach(p -> paid.merge(p.getInvoiceId(), p.getAmount(), BigDecimal::add));
        }
        return new Totals(total, paid, invoiceList.stream().collect(Collectors.groupingBy(CardInvoice::getCardId)));
    }

    private InvoiceSummary summary(CardInvoice i, CreditCard card, Totals t) {
        BigDecimal total = t.total().getOrDefault(i.getId(), BigDecimal.ZERO);
        BigDecimal paid = t.paid().getOrDefault(i.getId(), BigDecimal.ZERO);
        InvoiceStatus status = InvoiceStatus.of(total, paid, i.getClosingDate(), i.getDueDate(), LocalDate.now(clock));
        return new InvoiceSummary(i.getId(), i.getCardId(), card == null ? null : card.getName(), i.getClosingDate(), i.getDueDate(),
                total, paid, total.subtract(paid).max(BigDecimal.ZERO), status);
    }

    private CardResponse toResponse(CreditCard card, Totals t) {
        List<CardInvoice> mine = t.byCard().getOrDefault(card.getId(), List.of());
        LocalDate today = LocalDate.now(clock);
        BigDecimal committed = mine.stream().map(i -> summary(i, card, t).remaining()).reduce(BigDecimal.ZERO, BigDecimal::add);
        InvoiceSummary current = mine.stream().filter(i -> !i.getClosingDate().isBefore(today))
                .min(Comparator.comparing(CardInvoice::getClosingDate)).map(i -> summary(i, card, t)).orElse(null);
        BigDecimal open = mine.stream().map(i -> summary(i, card, t)).filter(s -> s.status() != InvoiceStatus.PAID)
                .map(InvoiceSummary::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CardResponse(card.getId(), card.getName(), card.getInstitution(), card.getBrand(), card.getCreditLimit(),
                card.getClosingDay(), card.getDueDay(), card.getPaymentAccountId(), card.isActive(), card.getNotes(), committed,
                card.getCreditLimit().subtract(committed), current, open);
    }

    private PurchaseResponse purchaseResponse(CardPurchase p) {
        List<CardInstallment> parts = installments.findByPurchaseIdOrderByNumberAsc(p.getId());
        Map<UUID, CardInvoice> inv = invoices.findAllByIdIn(parts.stream().map(CardInstallment::getInvoiceId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(CardInvoice::getId, Function.identity()));
        List<InstallmentLine> lines = parts.stream().map(i -> new InstallmentLine(i.getNumber(), i.getAmount(), i.getInvoiceId(),
                inv.get(i.getInvoiceId()).getClosingDate(), inv.get(i.getInvoiceId()).getDueDate(), i.getPaidDate())).toList();
        BigDecimal paidTotal = lines.stream().filter(l -> l.paidDate() != null).map(InstallmentLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int paidCount = (int) lines.stream().filter(l -> l.paidDate() != null).count();
        return new PurchaseResponse(p.getId(), p.getCardId(), p.getDescription(), p.getTotalAmount(), p.getInstallmentsCount(),
                p.getPurchaseDate(), p.getCategoryId(), p.getNotes(), lines, paidTotal, p.getTotalAmount().subtract(paidTotal),
                paidCount, lines.size() - paidCount);
    }

    // ---------- validações ----------

    private CreditCard lockCard(UUID userId, UUID cardId) {
        return cards.findForUpdate(cardId, userId).orElseThrow(() -> new NotFoundException("Cartão não encontrado."));
    }

    private CreditCard requireCard(UUID userId, UUID id) {
        return cards.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Cartão não encontrado."));
    }

    private CardPurchase requirePurchase(UUID userId, UUID id) {
        return purchases.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Compra não encontrada."));
    }

    private Account requireAccount(UUID userId, UUID id) {
        return accounts.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
    }

    private UUID validExpenseCategory(UUID userId, UUID id) {
        if (id == null) return null;
        Category category = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!category.isActive()) throw new BusinessRuleException("A categoria está inativa.", "categoryId");
        if (category.getType() == CategoryType.INCOME) throw new BusinessRuleException("Esta categoria não pode ser usada em despesas.", "categoryId");
        return category.getId();
    }

    private void assertNameFree(UUID userId, String name, UUID excludeId) {
        if (cards.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, excludeId)) {
            throw new ConflictException("Já existe um cartão com este nome.", "name");
        }
    }

    private static String clean(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
