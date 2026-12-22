package br.com.lifeflow.recurrence;

import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.recurrence.domain.Frequency;
import br.com.lifeflow.recurrence.domain.MonthMode;
import br.com.lifeflow.recurrence.domain.RecurrenceEngine;
import br.com.lifeflow.recurrence.domain.RecurrenceSpec;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceResponse;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operações sobre séries recorrentes. O cálculo das datas em si vive em {@link RecurrenceEngine} (puro e testado). */
@Service
public class RecurrenceService {

    private final RecurrenceRuleRepository rules;
    private final RecurrenceExceptionRepository exceptions;
    private final OccurrenceStateRepository states;

    public RecurrenceService(RecurrenceRuleRepository rules, RecurrenceExceptionRepository exceptions,
                             OccurrenceStateRepository states) {
        this.states = states;
        this.rules = rules;
        this.exceptions = exceptions;
    }

    @Transactional
    public RecurrenceRule create(UUID userId, RecurrenceRequest req, LocalDate start) {
        RecurrenceRule rule = new RecurrenceRule(userId);
        apply(rule, req, start);
        return rules.saveAndFlush(rule);
    }

    /** Substitui os parâmetros da regra. Valida combinações (por exemplo, data final antes do início). */
    @Transactional
    public void apply(RecurrenceRule rule, RecurrenceRequest req, LocalDate start) {
        if (req.until() != null && req.until().isBefore(start)) {
            throw new BusinessRuleException("A data final da repetição não pode ser anterior à data inicial.", "recurrence");
        }
        rule.set(req.frequency(), req.interval() == null ? 1 : req.interval(), req.weekdays(), req.monthMode(), req.monthDay(), start, req.until());
    }

    /** Cópia independente da regra (usada ao dividir uma série em "esta e as próximas"). */
    @Transactional
    public RecurrenceRule copy(UUID userId, RecurrenceRule src, LocalDate newStart) {
        RecurrenceRule copy = new RecurrenceRule(userId);
        copy.set(src.getFrequency(), src.getIntervalN(), src.weekdaySet(), src.getMonthMode(), src.getMonthDay(), newStart, src.getUntilDate());
        return rules.saveAndFlush(copy);
    }

    @Transactional
    public void skip(RecurrenceRule rule, LocalDate date) {
        if (!exceptions.existsByRuleIdAndOccurrenceDate(rule.getId(), date)) {
            exceptions.save(new RecurrenceException(rule.getUserId(), rule.getId(), date));
        }
    }

    /** Encerra a série no dia anterior a {@code date}; as ocorrências anteriores (histórico) permanecem. */
    @Transactional
    public void endBefore(RecurrenceRule rule, LocalDate date) {
        LocalDate last = date.minusDays(1);
        if (rule.getUntilDate() == null || last.isBefore(rule.getUntilDate())) rule.setUntilDate(last);
        rules.save(rule);
    }

    /** Não há nenhuma data antes desta: mexer "nesta e nas próximas" é mexer na série inteira. */
    @Transactional(readOnly = true)
    public boolean isFirst(RecurrenceRule rule, LocalDate occurrence) {
        return expand(rule, rule.getStartDate(), occurrence.minusDays(1)).isEmpty();
    }

    /**
     * Para onde vai cada data da série quando a repetição de {@code from} é arrastada para {@code to}: em séries mensais
     * e anuais mudam o mês e o dia; em séries com vários dias da semana, só o dia arrastado muda; nas demais, o mesmo
     * número de dias.
     */
    public UnaryOperator<LocalDate> shift(RecurrenceRule rule, LocalDate from, LocalDate to) {
        if (from.equals(to)) return UnaryOperator.identity();
        if (severalWeekdays(rule)) {
            return date -> date.getDayOfWeek() == from.getDayOfWeek() ? date.with(to.getDayOfWeek()) : date;
        }
        if (rule.getFrequency() == Frequency.MONTHLY || rule.getFrequency() == Frequency.YEARLY) {
            long months = ChronoUnit.MONTHS.between(YearMonth.from(from), YearMonth.from(to));
            return date -> {
                YearMonth month = YearMonth.from(date).plusMonths(months);
                if (rule.getFrequency() == Frequency.MONTHLY && rule.getMonthMode() == MonthMode.LAST_DAY) return month.atEndOfMonth();
                if (rule.getFrequency() == Frequency.MONTHLY && rule.getMonthMode() == MonthMode.LAST_BUSINESS_DAY) {
                    return RecurrenceEngine.lastBusinessDay(month);
                }
                return month.atDay(Math.min(to.getDayOfMonth(), month.lengthOfMonth()));
            };
        }
        long days = ChronoUnit.DAYS.between(from, to);
        return date -> date.plusDays(days);
    }

    /** Início da série inteira depois de arrastada. Com vários dias da semana, só recua: avançar apagaria os outros. */
    public LocalDate shiftedStart(RecurrenceRule rule, LocalDate from, LocalDate to) {
        LocalDate start = rule.getStartDate();
        LocalDate moved = shift(rule, from, to).apply(start);
        return severalWeekdays(rule) && moved.isAfter(start) ? start : moved;
    }

    private static boolean severalWeekdays(RecurrenceRule rule) {
        return rule.getFrequency() == Frequency.WEEKLY && rule.weekdaySet().size() > 1;
    }

    /** A regra depois de arrastada: os dias da semana ou do mês acompanham a mudança, e o fim da série também. */
    public RecurrenceRequest shifted(RecurrenceRule rule, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        boolean several = severalWeekdays(rule);
        Set<DayOfWeek> weekdays = rule.weekdaySet().stream()
                .map(day -> !several ? day.plus(Math.floorMod(days, 7L)) : day == from.getDayOfWeek() ? to.getDayOfWeek() : day)
                .collect(Collectors.toSet());
        Integer monthDay = rule.getMonthDay();
        // O dia do mês fica explícito quando a data inicial, num mês curto, não conseguiria guardá-lo.
        if (rule.getFrequency() == Frequency.MONTHLY && days != 0
                && (monthDay != null || to.getDayOfMonth() > 28)) monthDay = to.getDayOfMonth();
        LocalDate until = rule.getUntilDate() == null ? null : shift(rule, from, to).apply(rule.getUntilDate());
        return new RecurrenceRequest(rule.getFrequency(), rule.getIntervalN(), weekdays, rule.getMonthMode(), monthDay, until);
    }

    /**
     * Leva junto o que foi marcado em datas específicas (excluída, realizada, cancelada) quando essas datas mudam de
     * dia ou passam para a série nova criada por "esta e as próximas".
     */
    @Transactional
    public void moveMarks(String itemType, UUID fromItem, UUID toItem, RecurrenceRule fromRule, RecurrenceRule toRule,
                          Predicate<LocalDate> which, UnaryOperator<LocalDate> target) {
        List<RecurrenceException> skipped = exceptions.findByRuleId(fromRule.getId()).stream()
                .filter(e -> which.test(e.getOccurrenceDate())).toList();
        List<OccurrenceState> marked = states.findByItemTypeAndItemId(itemType, fromItem).stream()
                .filter(s -> which.test(s.getOccurrenceDate())).toList();
        exceptions.deleteAll(skipped);
        exceptions.flush();
        states.deleteAll(marked);
        states.flush();
        Set<LocalDate> used = new HashSet<>();
        for (RecurrenceException e : skipped) {
            LocalDate date = target.apply(e.getOccurrenceDate());
            if (used.add(date)) exceptions.save(new RecurrenceException(e.getUserId(), toRule.getId(), date));
        }
        used.clear();
        for (OccurrenceState s : marked) {
            if (!used.add(target.apply(s.getOccurrenceDate()))) continue;
            states.save(new OccurrenceState(s.getUserId(), itemType, toItem, target.apply(s.getOccurrenceDate()), s.getStatus(), s.getCompletedAt()));
        }
        exceptions.flush();
        states.flush();
    }

    /** Datas da série em [from, to], sem as ocorrências removidas. */
    @Transactional(readOnly = true)
    public List<LocalDate> expand(RecurrenceRule rule, LocalDate from, LocalDate to) {
        RecurrenceSpec spec = rule.toSpec();
        if (spec == null) return List.of();
        Set<LocalDate> skipped = exceptions.findByRuleId(rule.getId()).stream().map(RecurrenceException::getOccurrenceDate).collect(Collectors.toSet());
        return RecurrenceEngine.occurrences(spec, from, to).stream().filter(d -> !skipped.contains(d)).toList();
    }

    @Transactional(readOnly = true)
    public boolean occursOn(RecurrenceRule rule, LocalDate date) {
        return expand(rule, date, date).contains(date);
    }

    @Transactional(readOnly = true)
    public RecurrenceRule require(UUID userId, UUID id) {
        return rules.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Regra de recorrência não encontrada."));
    }

    @Transactional
    public void delete(RecurrenceRule rule) {
        rules.delete(rule);
    }

    public RecurrenceResponse toResponse(RecurrenceRule r) {
        return new RecurrenceResponse(r.getFrequency(), r.getIntervalN(), r.weekdaySet(), r.getMonthMode(), r.getMonthDay(), r.getStartDate(), r.getUntilDate());
    }
}
