package br.com.lifeflow.calendar.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Detecta sobreposição de horários no mesmo dia. Itens sem início e fim (ou de dia inteiro) não entram. */
public final class ConflictDetector {

    public record Slot(String id, LocalDate date, LocalTime start, LocalTime end) { }

    private ConflictDetector() { }

    public static Set<String> conflictingIds(List<Slot> slots) {
        Set<String> result = new HashSet<>();
        for (int i = 0; i < slots.size(); i++) {
            Slot a = slots.get(i);
            if (!timed(a)) continue;
            for (int j = i + 1; j < slots.size(); j++) {
                Slot b = slots.get(j);
                if (timed(b) && a.date().equals(b.date()) && a.start().isBefore(b.end()) && b.start().isBefore(a.end())) {
                    result.add(a.id());
                    result.add(b.id());
                }
            }
        }
        return result;
    }

    private static boolean timed(Slot s) {
        return s.date() != null && s.start() != null && s.end() != null && s.start().isBefore(s.end());
    }
}
