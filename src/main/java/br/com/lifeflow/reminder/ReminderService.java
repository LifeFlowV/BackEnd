package br.com.lifeflow.reminder;

import br.com.lifeflow.calendar.CalendarService;
import br.com.lifeflow.calendar.dto.CalendarItem;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.reminder.dto.ReminderDtos.Reminder;
import br.com.lifeflow.reminder.dto.ReminderDtos.Reminders;
import br.com.lifeflow.reminder.dto.ReminderDtos.Settings;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lembretes calculados na hora a partir do calendário (mesma ideia da ADR-016): nada é copiado, então concluir, pagar,
 * remarcar ou excluir o item já atualiza o lembrete, sem tarefa agendada no servidor (que hiberna no plano gratuito).
 */
@Service
public class ReminderService {

    // mesmas janelas de atraso usadas na tela inicial (DashboardService)
    static final int OVERDUE_BILL_DAYS = 180;
    static final int OVERDUE_TASK_DAYS = 90;
    static final int MAX_AHEAD = 30;

    private final CalendarService calendar;
    private final ReminderRepository repository;
    private final Clock clock;

    public ReminderService(CalendarService calendar, ReminderRepository repository, Clock clock) {
        this.calendar = calendar;
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Settings settings(UUID userId) {
        return repository.findSettings(userId).orElse(Settings.DEFAULT);
    }

    @Transactional
    public Settings save(UUID userId, Settings settings) {
        repository.saveSettings(userId, settings);
        return settings;
    }

    @Transactional(readOnly = true)
    public Reminders list(UUID userId, int ahead) {
        if (ahead < 0 || ahead > MAX_AHEAD) throw new BusinessRuleException("Informe de 0 a " + MAX_AHEAD + " dias.", "ahead");
        LocalDate today = LocalDate.now(clock);
        Settings s = settings(userId);
        LocalDate limit = today.plusDays(ahead);
        int lead = Math.max(s.eventsEnabled() ? s.eventDays() : 0, Math.max(s.tasksEnabled() ? s.taskDays() : 0, s.billsEnabled() ? s.billDays() : 0));

        List<CalendarItem> items = calendar.items(userId, today.minusDays(OVERDUE_BILL_DAYS), limit.plusDays(lead), null, null, null);
        Set<String> dismissed = repository.dismissedKeys(userId);
        Map<UUID, Reminder> overdueSeries = new HashMap<>();
        List<Reminder> out = new ArrayList<>();
        int hidden = 0;

        for (CalendarItem i : items) {
            Integer days = leadFor(i.type(), s);
            if (days == null || !isPending(i, today)) continue;
            LocalDate remindOn = i.date().minusDays(days);
            if (remindOn.isAfter(limit)) continue;
            String key = i.id() + "@" + i.date();
            boolean overdue = i.date().isBefore(today);
            boolean overdueRepeatedTask = overdue && i.recurring() && i.type().equals("TASK");
            if (dismissed.contains(key)) {
                hidden++;
                // dispensar a ocorrência mais recente de uma tarefa repetida também esconde as anteriores
                if (overdueRepeatedTask) overdueSeries.remove(i.sourceId());
                continue;
            }
            Reminder r = new Reminder(key, i.type(), i.sourceId(), i.title(), i.date(), i.startTime(), i.amount(), i.direction(),
                    i.location(), remindOn, ChronoUnit.DAYS.between(today, i.date()), overdue);
            // uma tarefa repetida esquecida vira um único aviso (o mais recente), não um por dia
            if (overdueRepeatedTask) overdueSeries.put(i.sourceId(), r);
            else out.add(r);
        }
        out.addAll(overdueSeries.values());
        out.sort(Comparator.comparing(Reminder::date)
                .thenComparing(r -> r.startTime() == null ? LocalTime.MIN : r.startTime())
                .thenComparing(Reminder::title));
        return new Reminders(today, out, hidden);
    }

    @Transactional
    public void dismiss(UUID userId, List<String> keys) {
        LocalDate oldest = LocalDate.now(clock).minusDays(OVERDUE_BILL_DAYS);
        repository.deleteDismissalsBefore(userId, oldest);   // o que saiu da janela não volta a aparecer
        for (String key : keys) repository.dismiss(userId, key, dateOf(key));
    }

    @Transactional
    public void restore(UUID userId) {
        repository.deleteDismissals(userId);
    }

    private static LocalDate dateOf(String key) {
        try {
            return LocalDate.parse(key.substring(key.indexOf('@') + 1));
        } catch (DateTimeParseException e) {
            throw new BusinessRuleException("Lembrete inválido.", "keys");
        }
    }

    /** Antecedência do grupo do item, ou null se o grupo está desligado. */
    private static Integer leadFor(String type, Settings s) {
        return switch (type) {
            case "EVENT" -> s.eventsEnabled() ? s.eventDays() : null;
            case "TASK" -> s.tasksEnabled() ? s.taskDays() : null;
            case "GOAL" -> null;                                    // meta não vence como uma conta
            default -> s.billsEnabled() ? s.billDays() : null;
        };
    }

    private static boolean isPending(CalendarItem i, LocalDate today) {
        if (i.done() || "CANCELED".equals(i.status()) || "SKIPPED".equals(i.status())) return false;
        boolean past = i.date().isBefore(today);
        return switch (i.type()) {
            case "EVENT" -> !past;                                  // compromisso que já passou não é cobrado
            case "TASK" -> !past || (i.overdue() && !i.date().isBefore(today.minusDays(OVERDUE_TASK_DAYS)));
            default -> i.amount() != null && i.amount().signum() > 0;   // fatura zerada não gera aviso
        };
    }
}
