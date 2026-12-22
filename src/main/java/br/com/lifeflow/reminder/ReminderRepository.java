package br.com.lifeflow.reminder;

import br.com.lifeflow.reminder.dto.ReminderDtos.Settings;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Preferências e dispensas. SQL direto: gravações são "upsert" e não há ciclo de vida de entidade a controlar. */
@Repository
public class ReminderRepository {

    private final JdbcTemplate jdbc;

    public ReminderRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<Settings> findSettings(UUID userId) {
        return jdbc.query("SELECT events_enabled, event_days, tasks_enabled, task_days, bills_enabled, bill_days FROM reminder_settings WHERE user_id = ?",
                (rs, n) -> new Settings(rs.getBoolean(1), rs.getInt(2), rs.getBoolean(3), rs.getInt(4), rs.getBoolean(5), rs.getInt(6)), userId)
                .stream().findFirst();
    }

    public void saveSettings(UUID userId, Settings s) {
        jdbc.update("""
                INSERT INTO reminder_settings (user_id, events_enabled, event_days, tasks_enabled, task_days, bills_enabled, bill_days)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET events_enabled = excluded.events_enabled, event_days = excluded.event_days,
                    tasks_enabled = excluded.tasks_enabled, task_days = excluded.task_days, bills_enabled = excluded.bills_enabled,
                    bill_days = excluded.bill_days, updated_at = now()
                """, userId, s.eventsEnabled(), s.eventDays(), s.tasksEnabled(), s.taskDays(), s.billsEnabled(), s.billDays());
    }

    public Set<String> dismissedKeys(UUID userId) {
        return new HashSet<>(jdbc.queryForList("SELECT reminder_key FROM reminder_dismissal WHERE user_id = ?", String.class, userId));
    }

    public void dismiss(UUID userId, String key, LocalDate itemDate) {
        jdbc.update("INSERT INTO reminder_dismissal (user_id, reminder_key, item_date) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                userId, key, itemDate);
    }

    public void deleteDismissalsBefore(UUID userId, LocalDate date) {
        jdbc.update("DELETE FROM reminder_dismissal WHERE user_id = ? AND item_date < ?", userId, date);
    }

    public void deleteDismissals(UUID userId) {
        jdbc.update("DELETE FROM reminder_dismissal WHERE user_id = ?", userId);
    }
}
