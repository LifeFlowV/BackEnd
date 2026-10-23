package br.com.lifeflow.calendar;

import static org.junit.jupiter.api.Assertions.*;

import br.com.lifeflow.calendar.domain.ConflictDetector;
import br.com.lifeflow.calendar.domain.ConflictDetector.Slot;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConflictDetectorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 19);

    private static Slot slot(String id, LocalDate date, String start, String end) {
        return new Slot(id, date, start == null ? null : LocalTime.parse(start), end == null ? null : LocalTime.parse(end));
    }

    @Test
    void detectaSobreposicaoNoMesmoDia() {
        Set<String> ids = ConflictDetector.conflictingIds(List.of(slot("a", DAY, "10:00", "12:00"), slot("b", DAY, "11:00", "13:00"), slot("c", DAY, "14:00", "15:00")));
        assertEquals(Set.of("a", "b"), ids);
    }

    @Test
    void horariosEmSequenciaNaoConflitam() {
        assertTrue(ConflictDetector.conflictingIds(List.of(slot("a", DAY, "10:00", "11:00"), slot("b", DAY, "11:00", "12:00"))).isEmpty());
    }

    @Test
    void diasDiferentesNaoConflitam() {
        assertTrue(ConflictDetector.conflictingIds(List.of(slot("a", DAY, "10:00", "11:00"), slot("b", DAY.plusDays(1), "10:00", "11:00"))).isEmpty());
    }

    @Test
    void itensSemHorarioCompletoSaoIgnorados() {
        assertTrue(ConflictDetector.conflictingIds(List.of(slot("a", DAY, null, null), slot("b", DAY, "10:00", null), slot("c", DAY, "10:00", "11:00"))).isEmpty());
    }

    @Test
    void blocoContidoEmOutroConflita() {
        assertEquals(Set.of("a", "b"), ConflictDetector.conflictingIds(List.of(slot("a", DAY, "08:00", "18:00"), slot("b", DAY, "10:00", "11:00"))));
    }
}
