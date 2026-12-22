package br.com.lifeflow.reminder.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class ReminderDtos {
    private ReminderDtos() { }

    /** Antecedência, em dias, de cada grupo de lembretes. */
    public record Settings(@NotNull Boolean eventsEnabled, @NotNull @Min(0) @Max(30) Integer eventDays,
                           @NotNull Boolean tasksEnabled, @NotNull @Min(0) @Max(30) Integer taskDays,
                           @NotNull Boolean billsEnabled, @NotNull @Min(0) @Max(30) Integer billDays) {
        public static final Settings DEFAULT = new Settings(true, 1, true, 0, true, 3);
    }

    /**
     * {@code key} é estável enquanto o item não muda de data. {@code remindOn} é o dia a partir do qual o lembrete vale
     * (no futuro só aparece quando a consulta pede {@code ahead}, para agendar notificações no aparelho).
     */
    public record Reminder(String key, String type, UUID sourceId, String title, LocalDate date, LocalTime startTime,
                           BigDecimal amount, String direction, String location, LocalDate remindOn, long daysUntil, boolean overdue) { }

    public record Reminders(LocalDate today, List<Reminder> items, int dismissed) { }

    public static final String KEY_PATTERN =
            "^(TASK|EVENT|BILL|RECURRING_BILL|DEBT_INSTALLMENT|INVOICE_DUE):[0-9a-f-]{36}(:\\d{4}-\\d{2}-\\d{2})?@\\d{4}-\\d{2}-\\d{2}$";

    public record DismissRequest(@NotEmpty @Size(max = 200) List<@NotNull @Pattern(regexp = KEY_PATTERN, message = "Lembrete inválido.") String> keys) { }
}
