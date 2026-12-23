package br.com.lifeflow.goal;

import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.goal.dto.GoalDtos.EntryRequest;
import br.com.lifeflow.goal.dto.GoalDtos.EntryResponse;
import br.com.lifeflow.goal.dto.GoalDtos.GoalRequest;
import br.com.lifeflow.goal.dto.GoalDtos.GoalResponse;
import br.com.lifeflow.goal.dto.GoalDtos.GoalsOverview;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SavingsGoalService {

    private final SavingsGoalRepository goals;
    private final SavingsGoalEntryRepository entries;
    private final Clock clock;

    public SavingsGoalService(SavingsGoalRepository goals, SavingsGoalEntryRepository entries, Clock clock) {
        this.goals = goals;
        this.entries = entries;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public GoalsOverview overview(UUID userId) {
        Map<UUID, List<SavingsGoalEntry>> byGoal = entries.findByUserIdOrderByEntryDateAscCreatedAtAsc(userId).stream()
                .collect(Collectors.groupingBy(SavingsGoalEntry::getGoalId));
        List<GoalResponse> list = goals.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(g -> response(g, byGoal.getOrDefault(g.getId(), List.of()))).toList();
        return new GoalsOverview(sum(list, GoalResponse::targetAmount), sum(list, GoalResponse::saved), list);
    }

    @Transactional
    public GoalResponse create(UUID userId, GoalRequest req) {
        assertNotPast(req.targetDate());
        SavingsGoal goal = new SavingsGoal(userId);
        fill(goal, req);
        return response(goals.saveAndFlush(goal), List.of());
    }

    @Transactional
    public GoalResponse update(UUID userId, UUID id, GoalRequest req) {
        SavingsGoal goal = lock(userId, id);
        // Um prazo que já venceu pode continuar lá; só não dá para escolher outro no passado.
        if (!Objects.equals(req.targetDate(), goal.getTargetDate())) assertNotPast(req.targetDate());
        fill(goal, req);
        return response(goals.saveAndFlush(goal), entriesOf(goal));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        goals.delete(lock(userId, id)); // os lançamentos saem junto (ON DELETE CASCADE), e o dinheiro volta a ficar livre
    }

    @Transactional
    public GoalResponse addEntry(UUID userId, UUID goalId, EntryRequest req) {
        SavingsGoal goal = lock(userId, goalId);
        BigDecimal amount = MoneyRules.round(req.amount());
        if (amount.signum() == 0) throw new BusinessRuleException("Informe um valor diferente de zero.", "amount");
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.date() != null ? req.date() : today;
        if (date.isAfter(today)) throw new BusinessRuleException("A data não pode ser futura.", "date");
        if (saved(entriesOf(goal)).add(amount).signum() < 0) {
            throw new BusinessRuleException("Não é possível retirar mais do que está guardado.", "amount");
        }
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        entries.saveAndFlush(new SavingsGoalEntry(userId, goalId, amount, date, note));
        return response(goal, entriesOf(goal));
    }

    @Transactional
    public GoalResponse deleteEntry(UUID userId, UUID goalId, UUID entryId) {
        SavingsGoal goal = lock(userId, goalId);
        SavingsGoalEntry entry = entries.findByIdAndUserIdAndGoalId(entryId, userId, goalId)
                .orElseThrow(() -> new NotFoundException("Lançamento não encontrado."));
        if (saved(entriesOf(goal)).subtract(entry.getAmount()).signum() < 0) {
            throw new BusinessRuleException("Excluir este lançamento deixaria o total guardado negativo.");
        }
        entries.delete(entry);
        entries.flush();
        return response(goal, entriesOf(goal));
    }

    // ---------- internos ----------

    private SavingsGoal lock(UUID userId, UUID id) {
        return goals.lockByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Meta não encontrada."));
    }

    private static void fill(SavingsGoal goal, GoalRequest req) {
        goal.fill(req.name().trim(), MoneyRules.round(req.targetAmount()), req.targetDate());
    }

    private void assertNotPast(LocalDate targetDate) {
        if (targetDate != null && targetDate.isBefore(LocalDate.now(clock))) {
            throw new BusinessRuleException("O prazo não pode ser uma data que já passou.", "targetDate");
        }
    }

    private List<SavingsGoalEntry> entriesOf(SavingsGoal goal) {
        return entries.findByUserIdAndGoalIdOrderByEntryDateAscCreatedAtAsc(goal.getUserId(), goal.getId());
    }

    private static BigDecimal saved(List<SavingsGoalEntry> list) {
        return list.stream().map(SavingsGoalEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private GoalResponse response(SavingsGoal goal, List<SavingsGoalEntry> list) {
        BigDecimal saved = saved(list);
        BigDecimal remaining = goal.getTargetAmount().subtract(saved).max(BigDecimal.ZERO);
        return new GoalResponse(goal.getId(), goal.getName(), goal.getTargetAmount(), goal.getTargetDate(), saved, remaining,
                perMonth(remaining, goal.getTargetDate()),
                list.stream().map(e -> new EntryResponse(e.getId(), e.getAmount(), e.getEntryDate(), e.getNote())).toList());
    }

    /** Conta o mês atual e o do prazo: de dezembro a junho são 7 meses. Arredonda para cima, para fechar no prazo. */
    private BigDecimal perMonth(BigDecimal remaining, LocalDate targetDate) {
        LocalDate today = LocalDate.now(clock);
        if (targetDate == null || remaining.signum() == 0 || targetDate.isBefore(today)) return null;
        long months = ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.from(targetDate)) + 1;
        return remaining.divide(BigDecimal.valueOf(months), MoneyRules.SCALE, RoundingMode.UP);
    }

    private static BigDecimal sum(List<GoalResponse> list, Function<GoalResponse, BigDecimal> value) {
        return list.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
