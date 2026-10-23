package br.com.lifeflow.recurrence;

import static org.junit.jupiter.api.Assertions.*;

import br.com.lifeflow.recurrence.domain.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RecurrenceEngineTest {

    private static LocalDate d(int y, int m, int day) { return LocalDate.of(y, m, day); }

    private static RecurrenceSpec weekly(int interval, LocalDate start, LocalDate until, DayOfWeek... days) {
        return new RecurrenceSpec(Frequency.WEEKLY, interval, Set.of(days), null, null, start, until);
    }

    private static RecurrenceSpec monthly(LocalDate start, Integer day, MonthMode mode) {
        return new RecurrenceSpec(Frequency.MONTHLY, 1, null, mode, day, start, null);
    }

    @Test
    void diariaComIntervaloDeDois() {
        var spec = new RecurrenceSpec(Frequency.DAILY, 2, null, null, null, d(2026, 10, 1), null);
        assertEquals(List.of(d(2026, 10, 1), d(2026, 10, 3), d(2026, 10, 5), d(2026, 10, 7), d(2026, 10, 9)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 10, 10)));
    }

    @Test
    void diariaIniciaNaPrimeiraOcorrenciaDaJanelaMesmoComInicioDistante() {
        var spec = new RecurrenceSpec(Frequency.DAILY, 1, null, null, null, d(2000, 1, 1), null);
        assertEquals(3, RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 10, 3)).size());
    }

    @Test
    void academiaSegundaQuartaESexta() {
        var spec = weekly(1, d(2026, 10, 5), null, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        assertEquals(List.of(d(2026, 10, 5), d(2026, 10, 7), d(2026, 10, 9), d(2026, 10, 12), d(2026, 10, 14), d(2026, 10, 16)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 5), d(2026, 10, 18)));
        assertEquals(List.of(d(2026, 10, 19), d(2026, 10, 21), d(2026, 10, 23)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 19), d(2026, 10, 25)));
    }

    @Test
    void quinzenalAlternaSemanas() {
        var spec = weekly(2, d(2026, 10, 5), null, DayOfWeek.MONDAY);
        assertEquals(List.of(d(2026, 10, 5), d(2026, 10, 19), d(2026, 11, 2)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 11, 8)));
    }

    @Test
    void semanalSemDiasUsaODiaDaDataInicial() {
        var spec = weekly(1, d(2026, 10, 7), null);
        assertEquals(List.of(d(2026, 10, 7), d(2026, 10, 14)), RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 10, 15)));
    }

    @Test
    void naoGeraOcorrenciasAntesDoInicio() {
        var spec = weekly(1, d(2026, 10, 7), null, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
        assertEquals(List.of(d(2026, 10, 7), d(2026, 10, 12)), RecurrenceEngine.occurrences(spec, d(2026, 9, 1), d(2026, 10, 13)));
    }

    @Test
    void respeitaADataFinal() {
        var spec = weekly(1, d(2026, 10, 5), d(2026, 10, 12), DayOfWeek.MONDAY);
        assertEquals(List.of(d(2026, 10, 5), d(2026, 10, 12)), RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 12, 31)));
    }

    @Test
    void internetTodoDia10() {
        var spec = monthly(d(2026, 10, 10), 10, MonthMode.DAY_OF_MONTH);
        assertEquals(List.of(d(2026, 10, 10), d(2026, 11, 10), d(2026, 12, 10)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 12, 31)));
    }

    @Test
    void dia31EmMesesCurtosUsaOUltimoDia() {
        var spec = monthly(d(2026, 1, 31), 31, MonthMode.DAY_OF_MONTH);
        assertEquals(List.of(d(2026, 1, 31), d(2026, 2, 28), d(2026, 3, 31), d(2026, 4, 30)),
                RecurrenceEngine.occurrences(spec, d(2026, 1, 1), d(2026, 4, 30)));
    }

    @Test
    void dia29DeFevereiroEmAnoBissextoENaoBissexto() {
        var spec = monthly(d(2027, 12, 29), 29, MonthMode.DAY_OF_MONTH);
        assertEquals(List.of(d(2028, 2, 29), d(2029, 2, 28)),
                List.of(RecurrenceEngine.occurrences(spec, d(2028, 2, 1), d(2028, 2, 29)).get(0),
                        RecurrenceEngine.occurrences(spec, d(2029, 2, 1), d(2029, 2, 28)).get(0)));
    }

    @Test
    void salarioNoUltimoDiaUtilDoMes() {
        var spec = monthly(d(2026, 10, 1), null, MonthMode.LAST_BUSINESS_DAY);
        assertEquals(List.of(d(2026, 10, 30), d(2026, 11, 30), d(2026, 12, 31), d(2027, 1, 29)),
                RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2027, 1, 31)));
        assertEquals(d(2026, 10, 30), RecurrenceEngine.lastBusinessDay(YearMonth.of(2026, 10)));
    }

    @Test
    void ultimoDiaDoMes() {
        var spec = monthly(d(2026, 1, 15), null, MonthMode.LAST_DAY);
        assertEquals(List.of(d(2026, 1, 31), d(2026, 2, 28), d(2026, 3, 31)),
                RecurrenceEngine.occurrences(spec, d(2026, 1, 1), d(2026, 3, 31)));
    }

    @Test
    void bimestralAlternaMeses() {
        var spec = new RecurrenceSpec(Frequency.MONTHLY, 2, null, null, null, d(2026, 1, 15), null);
        assertEquals(List.of(d(2026, 1, 15), d(2026, 3, 15), d(2026, 5, 15)),
                RecurrenceEngine.occurrences(spec, d(2026, 1, 1), d(2026, 5, 31)));
    }

    @Test
    void mensalComDiaMenorQueOInicioNaoGeraOcorrenciaAntesDoInicio() {
        var spec = monthly(d(2026, 10, 20), 10, MonthMode.DAY_OF_MONTH);
        assertEquals(List.of(d(2026, 11, 10)), RecurrenceEngine.occurrences(spec, d(2026, 10, 1), d(2026, 11, 30)));
    }

    @Test
    void anualEmDia29DeFevereiro() {
        var spec = new RecurrenceSpec(Frequency.YEARLY, 1, null, null, null, d(2028, 2, 29), null);
        assertEquals(List.of(d(2028, 2, 29), d(2029, 2, 28), d(2030, 2, 28), d(2031, 2, 28), d(2032, 2, 29)),
                RecurrenceEngine.occurrences(spec, d(2028, 1, 1), d(2032, 12, 31)));
    }

    @Test
    void occursOnEJanelaInvertida() {
        var spec = monthly(d(2026, 10, 10), 10, MonthMode.DAY_OF_MONTH);
        assertTrue(RecurrenceEngine.occursOn(spec, d(2026, 11, 10)));
        assertFalse(RecurrenceEngine.occursOn(spec, d(2026, 11, 11)));
        assertEquals(0, RecurrenceEngine.occurrences(spec, d(2026, 12, 1), d(2026, 11, 1)).size());
    }

    @Test
    void rejeitaRegrasInvalidas() {
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceSpec(Frequency.DAILY, 0, null, null, null, d(2026, 1, 1), null));
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceSpec(Frequency.DAILY, 1, null, null, null, d(2026, 1, 10), d(2026, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceSpec(Frequency.MONTHLY, 1, null, null, 32, d(2026, 1, 1), null));
    }
}
