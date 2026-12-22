package br.com.lifeflow.google;

import br.com.lifeflow.event.ExternalEvent;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * O que os dois lados têm em comum, já no formato do app (limites de tamanho, minutos). É o que se compara para saber
 * quem mudou o quê desde a última sincronização.
 */
record EventFields(String title, String description, LocalDate date, LocalTime startTime, LocalTime endTime, boolean allDay,
                   String location) {

    EventFields {
        title = title == null || title.isBlank() ? "(sem título)" : cut(title.trim(), 160);
        description = blankToNull(description, 1000);
        location = blankToNull(location, 160);
        startTime = allDay || startTime == null ? null : startTime.truncatedTo(ChronoUnit.MINUTES);
        endTime = allDay || endTime == null ? null : endTime.truncatedTo(ChronoUnit.MINUTES);
    }

    ExternalEvent toExternal() {
        return new ExternalEvent(title, description, date, startTime, endTime, allDay, location);
    }

    boolean sameSchedule(EventFields other) {
        return date.equals(other.date) && allDay == other.allDay && Objects.equals(startTime, other.startTime)
                && Objects.equals(endTime, other.endTime);
    }

    /**
     * Junta as duas mudanças sobre a versão {@code base}: o que só um lado mudou vale o dele; se os dois mudaram a
     * mesma coisa, vale o que está no app.
     */
    static EventFields merge(EventFields base, EventFields local, EventFields remote) {
        boolean localMoved = !local.sameSchedule(base);
        EventFields schedule = localMoved ? local : remote;
        return new EventFields(
                pick(base.title, local.title, remote.title),
                pick(base.description, local.description, remote.description),
                schedule.date, schedule.startTime, schedule.endTime, schedule.allDay,
                pick(base.location, local.location, remote.location));
    }

    private static String pick(String base, String local, String remote) {
        return Objects.equals(local, base) ? remote : local;
    }

    private static String blankToNull(String value, int max) {
        return value == null || value.isBlank() ? null : cut(value.trim(), max);
    }

    private static String cut(String value, int max) {
        if (value.length() <= max) return value;
        int end = Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max;
        return value.substring(0, end).trim();
    }
}
