package br.com.lifeflow.statement;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.card.CardService;
import br.com.lifeflow.card.domain.InvoiceStatus;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.debt.DebtService;
import br.com.lifeflow.debt.domain.InstallmentStatus;
import br.com.lifeflow.eventplan.EventCostItemRepository;
import br.com.lifeflow.recurring.RecurringService;
import br.com.lifeflow.recurring.RecurringTemplate;
import br.com.lifeflow.recurring.RecurringTemplateRepository;
import br.com.lifeflow.recurring.dto.RecurringDtos.SettleRecurringRequest;
import br.com.lifeflow.statement.domain.StatementMatcher;
import br.com.lifeflow.statement.domain.StatementMatcher.Candidate;
import br.com.lifeflow.statement.domain.StatementMatcher.Kind;
import br.com.lifeflow.statement.domain.StatementText;
import br.com.lifeflow.statement.dto.StatementDtos.*;
import br.com.lifeflow.transaction.*;
import br.com.lifeflow.transaction.dto.TransactionRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Importação de extrato enviado pela pessoa (não há conexão com banco). Todo lançamento importado nasce LIQUIDADO na data
 * do extrato e passa pelas mesmas regras dos lançamentos manuais; uma conta prevista igual é dada como paga em vez de
 * duplicada. A importação é tudo ou nada.
 */
@Service
public class StatementImportService {

    /** Folga da busca no banco: maior que a janela de qualquer tipo de casamento. */
    private static final int SEARCH_DAYS = 16;

    private final FinancialTransactionRepository txs;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final RecurringTemplateRepository templates;
    private final TransactionService transactions;
    private final RecurringService recurring;
    private final CardService cards;
    private final DebtService debts;
    private final StatementImportRepository history;
    private final EventCostItemRepository costItems;
    private final Clock clock;

    public StatementImportService(FinancialTransactionRepository txs, AccountRepository accounts, CategoryRepository categories,
                                  RecurringTemplateRepository templates, TransactionService transactions, RecurringService recurring,
                                  CardService cards, DebtService debts, StatementImportRepository history,
                                  EventCostItemRepository costItems, Clock clock) {
        this.txs = txs;
        this.accounts = accounts;
        this.categories = categories;
        this.templates = templates;
        this.transactions = transactions;
        this.recurring = recurring;
        this.cards = cards;
        this.debts = debts;
        this.history = history;
        this.costItems = costItems;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID userId, PreviewRequest request) {
        Account account = requireAccount(userId, request.accountId());
        LocalDate today = LocalDate.now(clock);
        List<Line> lines = request.lines();
        Set<String> refs = lines.stream().map(Line::ref).collect(Collectors.toSet());
        Set<String> imported = new HashSet<>(txs.findImportRefs(userId, account.getId(), refs));

        List<StatementMatcher.Row> rows = new ArrayList<>();
        LineStatus[] status = new LineStatus[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (imported.contains(line.ref())) status[i] = LineStatus.IMPORTED;
            else if (line.date().isAfter(today)) status[i] = LineStatus.FUTURE;
            else if (line.date().isBefore(account.getOpeningDate())) status[i] = LineStatus.BEFORE_OPENING;
            else rows.add(new StatementMatcher.Row(i, line.date(), MoneyRules.round(line.amount()), line.description()));
        }

        Map<Integer, Candidate> matches = rows.isEmpty() ? Map.of()
                : StatementMatcher.match(rows, candidates(userId, account, rows, refs));
        CategoryMemory memory = categoryMemory(userId);

        List<LinePreview> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Candidate match = matches.get(i);
            LineStatus s = status[i] != null ? status[i] : match == null ? LineStatus.NEW : LineStatus.valueOf(match.kind().name());
            TransactionType type = line.amount().signum() < 0 ? TransactionType.EXPENSE : TransactionType.INCOME;
            out.add(new LinePreview(line.ref(), s,
                    match == null ? null : match.id(), match == null ? null : match.description(), match == null ? null : match.matchDate(),
                    memory.suggest(type, line.description())));
        }
        return new Preview(account.getOpeningDate(), out);
    }

    @Transactional
    public ImportResult importEntries(UUID userId, ImportRequest request) {
        Account account = requireAccount(userId, request.accountId());
        LocalDate today = LocalDate.now(clock);
        Set<String> refs = request.entries().stream().map(e -> e.line().ref()).collect(Collectors.toSet());
        Set<String> imported = new HashSet<>(txs.findImportRefs(userId, account.getId(), refs));

        int created = 0;
        int settled = 0;
        int skipped = 0;
        Map<FinancialTransaction, Boolean> touched = new LinkedHashMap<>();   // transação -> era uma prevista?
        for (Entry entry : request.entries()) {
            Line line = entry.line();
            if (!imported.add(line.ref())) {   // já importada antes, ou repetida no mesmo envio
                skipped++;
                continue;
            }
            try {
                if (line.date().isAfter(today)) throw new BusinessRuleException("A data ainda não chegou.", "date");
                if (line.date().isBefore(account.getOpeningDate())) {
                    throw new BusinessRuleException("A data é anterior ao saldo inicial da conta.", "date");
                }
                if (line.amount().signum() == 0) throw new BusinessRuleException("O valor não pode ser zero.", "amount");
                UUID id = apply(userId, account, entry);
                FinancialTransaction tx = txs.findByIdAndUserId(id, userId).orElseThrow();
                tx.importedFrom(line.ref());
                touched.put(tx, entry.action() == Action.SETTLE_PLANNED);
                if (entry.action() == Action.CREATE) created++;
                else settled++;
            } catch (BusinessRuleException e) {
                String name = line.description().length() > 40 ? line.description().substring(0, 40) + "…" : line.description();
                throw new BusinessRuleException("\"" + name + "\": " + e.getMessage(), "entries");
            }
        }
        txs.flush();   // grava antes de guardar a versão de cada uma
        UUID importId = touched.isEmpty() ? null : history.create(userId, account.getId(), created, settled, touched.entrySet().stream()
                .map(e -> new StatementImportRepository.Item(e.getKey().getId(), e.getValue(), e.getKey().getVersion())).toList());
        return new ImportResult(importId, created, settled, skipped);
    }

    // ---------- desfazer ----------

    private static final int RECENT_IMPORTS = 5;

    @Transactional(readOnly = true)
    public List<ImportSummary> recent(UUID userId) {
        return history.recent(userId, RECENT_IMPORTS).stream().map(batch -> {
            Plan plan = plan(userId, batch.id());
            return new ImportSummary(batch.id(), batch.accountId(), batch.accountName(), batch.createdAt(), batch.created(), batch.settled(),
                    plan.remove().size(), plan.reopen().size(), plan.changed().stream()
                            .map(t -> new ChangedLine(t.getDescription(), t.getAmount(), t.getCompetenceDate())).toList());
        }).toList();
    }

    /**
     * Desfaz uma importação. Como no resto do app, o que está liquidado não é apagado nem volta a previsto: cada
     * lançamento dela é ESTORNADO. A conta prevista que ela deu como paga volta a ficar em aberto (um novo lançamento
     * previsto, igual) e a data da conta recorrente é liberada. A linha do extrato pode ser importada de novo.
     * O que a pessoa alterou, estornou ou cancelou depois fica como está.
     */
    @Transactional
    public UndoResult undo(UUID userId, UUID importId) {
        if (!history.lock(userId, importId)) throw new NotFoundException("Importação não encontrada.");
        Plan plan = plan(userId, importId);
        for (FinancialTransaction t : plan.reopen()) {
            FinancialTransaction open = txs.save(t.openCopy());
            costItems.findByUserIdAndTransactionId(userId, t.getId()).forEach(item -> item.setTransactionId(open.getId()));
            reverse(t);
        }
        for (FinancialTransaction t : plan.remove()) {
            if (t.getSourceType() == SourceType.RECURRING) txs.releaseOccurrence(t.getId());
            reverse(t);
        }
        txs.flush();
        history.delete(importId);
        return new UndoResult(plan.remove().size(), plan.reopen().size(), plan.changed().size());
    }

    private void reverse(FinancialTransaction t) {
        t.importedFrom(null);
        transactions.reverseImported(t);
    }

    private record Plan(List<FinancialTransaction> remove, List<FinancialTransaction> reopen, List<FinancialTransaction> changed) { }

    private Plan plan(UUID userId, UUID importId) {
        Plan plan = new Plan(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        Map<UUID, StatementImportRepository.Item> items = history.items(importId).stream()
                .collect(Collectors.toMap(StatementImportRepository.Item::transactionId, i -> i));
        for (FinancialTransaction t : txs.findAllById(items.keySet())) {
            if (!t.getUserId().equals(userId)) continue;
            StatementImportRepository.Item item = items.get(t.getId());
            if (t.getVersion() != item.version()) plan.changed().add(t);
            else if (item.settledPlanned()) plan.reopen().add(t);
            else plan.remove().add(t);
        }
        return plan;
    }

    /** Grava uma linha e devolve o id da transação resultante. */
    private UUID apply(UUID userId, Account account, Entry entry) {
        Line line = entry.line();
        BigDecimal amount = MoneyRules.round(line.amount().abs());
        TransactionType type = line.amount().signum() < 0 ? TransactionType.EXPENSE : TransactionType.INCOME;
        if (entry.action() == Action.CREATE) {
            String description = line.description().trim();
            if (description.length() > 120) description = description.substring(0, 120).trim();
            return transactions.create(userId, new TransactionRequest(type, description, amount, line.date(), null,
                    account.getId(), entry.categoryId(), null, true, line.date(), null, Set.of())).id();
        }
        if (entry.matchId() == null) throw new BusinessRuleException("Informe a conta prevista.");
        if (entry.action() == Action.SETTLE_PLANNED) {
            FinancialTransaction planned = txs.findByIdAndUserId(entry.matchId(), userId)
                    .orElseThrow(() -> new NotFoundException("Transação não encontrada."));
            requireSame(account, amount, type, planned.getAccountId(), planned.getAmount(), planned.getType());
            return transactions.settle(userId, planned.getId(), line.date()).id();
        }
        RecurringTemplate template = templates.findByIdAndUserId(entry.matchId(), userId)
                .orElseThrow(() -> new NotFoundException("Obrigação recorrente não encontrada."));
        requireSame(account, amount, type, template.getAccountId(), template.getAmount(), template.getType());
        if (entry.matchDate() == null) throw new BusinessRuleException("Informe a data da conta recorrente.");
        return recurring.settle(userId, template.getId(), new SettleRecurringRequest(entry.matchDate(), line.date())).transactionId();
    }

    private static void requireSame(Account account, BigDecimal amount, TransactionType type,
                                    UUID otherAccount, BigDecimal otherAmount, TransactionType otherType) {
        if (!account.getId().equals(otherAccount) || amount.compareTo(otherAmount) != 0 || type != otherType) {
            throw new BusinessRuleException("A conta prevista mudou. Envie o arquivo de novo.");
        }
    }

    private List<Candidate> candidates(UUID userId, Account account, List<StatementMatcher.Row> rows, Set<String> refs) {
        LocalDate from = rows.stream().map(StatementMatcher.Row::date).min(Comparator.naturalOrder()).orElseThrow().minusDays(SEARCH_DAYS);
        LocalDate to = rows.stream().map(StatementMatcher.Row::date).max(Comparator.naturalOrder()).orElseThrow().plusDays(SEARCH_DAYS);
        List<Candidate> out = new ArrayList<>();

        for (FinancialTransaction t : txs.findForStatement(userId, account.getId(), from, to)) {
            if (t.getImportRef() != null && refs.contains(t.getImportRef())) continue;   // já casado pela própria linha
            boolean credit = t.getType() == TransactionType.INCOME || t.getType() == TransactionType.TRANSFER_IN;
            BigDecimal amount = credit ? t.getAmount() : t.getAmount().negate();
            if (t.getStatus() == TransactionStatus.PLANNED) {
                if (t.getType() != TransactionType.INCOME && t.getType() != TransactionType.EXPENSE) continue;
                out.add(new Candidate(Kind.PLANNED, t.getId(), amount, Arrays.asList(t.getDueDate(), t.getCompetenceDate()),
                        t.getDescription(), t.getDueDate(), false));
            } else {
                out.add(new Candidate(Kind.REGISTERED, t.getId(), amount, Arrays.asList(t.getSettledDate(), t.getCompetenceDate()),
                        t.getDescription(), t.getSettledDate(), t.getImportRef() != null));
            }
        }

        Set<UUID> ownTemplates = templates.findByUserId(userId).stream()
                .filter(t -> t.getAccountId().equals(account.getId())).map(RecurringTemplate::getId).collect(Collectors.toSet());
        if (!ownTemplates.isEmpty()) {
            recurring.occurrences(userId, from, to).stream().filter(o -> !o.settled() && ownTemplates.contains(o.templateId()))
                    .forEach(o -> out.add(new Candidate(Kind.RECURRING, o.templateId(),
                            o.type() == TransactionType.INCOME ? o.amount() : o.amount().negate(), List.of(o.date()),
                            o.description(), o.date(), false)));
        }

        cards.listInvoices(userId, null, from, to).stream()
                .filter(i -> i.status() != InvoiceStatus.PAID && i.remaining().signum() > 0)
                .forEach(i -> out.add(new Candidate(Kind.INVOICE, i.id(), i.remaining().negate(), List.of(i.dueDate()),
                        "Fatura " + i.cardName(), i.dueDate(), false)));
        debts.installmentsBetween(userId, from, to).stream()
                .filter(i -> i.status() != InstallmentStatus.PAID && i.remaining().signum() > 0)
                .forEach(i -> out.add(new Candidate(Kind.DEBT, i.id(), i.remaining().negate(), List.of(i.dueDate()),
                        i.debtName() + " — parcela " + i.number() + "/" + i.count(), i.dueDate(), false)));
        return out;
    }

    /** Categorias já usadas, da mais recente para a mais antiga (só as ativas e compatíveis com o tipo). */
    private CategoryMemory categoryMemory(UUID userId) {
        Map<UUID, Category> active = categories.findByUserId(userId).stream().filter(Category::isActive)
                .collect(Collectors.toMap(Category::getId, c -> c));
        List<FinancialTransaction> known = new ArrayList<>();
        for (FinancialTransaction t : txs.findTop2000ByUserIdAndCategoryIdIsNotNullOrderByCompetenceDateDesc(userId)) {
            Category category = active.get(t.getCategoryId());
            if (category == null || (t.getType() != TransactionType.INCOME && t.getType() != TransactionType.EXPENSE)) continue;
            CategoryType needed = t.getType() == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
            if (category.getType() == CategoryType.BOTH || category.getType() == needed) known.add(t);
        }
        return new CategoryMemory(known);
    }

    private record CategoryMemory(List<FinancialTransaction> known) {
        /** Primeiro a mesma descrição; depois um lançamento cujas palavras aparecem todas na linha do extrato. */
        UUID suggest(TransactionType type, String description) {
            String normalized = StatementText.normalize(description);
            return known.stream().filter(t -> t.getType() == type && StatementText.normalize(t.getDescription()).equals(normalized))
                    .findFirst()
                    .or(() -> known.stream().filter(t -> t.getType() == type && StatementText.covers(description, t.getDescription())).findFirst())
                    .map(FinancialTransaction::getCategoryId).orElse(null);
        }
    }

    private Account requireAccount(UUID userId, UUID id) {
        Account account = accounts.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        if (account.isArchived()) {
            throw new BusinessRuleException("A conta está arquivada. Reative-a para lançar movimentações.", "accountId");
        }
        return account;
    }
}
