package br.com.lifeflow.recurrence;

import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.recurrence.domain.RecurrenceEngine;
import br.com.lifeflow.recurrence.domain.RecurrenceSpec;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operações sobre séries recorrentes. O cálculo das datas em si vive em {@link RecurrenceEngine} (puro e testado). */
@Service
public class RecurrenceService {

    private final RecurrenceRuleRepository rules;
    private final RecurrenceExceptionRepository exceptions;

    public RecurrenceService(RecurrenceRuleRepository rules, RecurrenceExceptionRepository exceptions) {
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
