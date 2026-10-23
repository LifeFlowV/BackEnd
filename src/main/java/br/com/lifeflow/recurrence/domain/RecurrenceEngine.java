package br.com.lifeflow.recurrence.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Calcula ocorrências de uma regra num intervalo, sem persistir nada. Meses curtos e anos bissextos são tratados. */
public final class RecurrenceEngine {

    private static final int SAFETY_LIMIT = 10_000;

    private RecurrenceEngine() { }

    /** Datas da série em [from, to] (inclusivas), em ordem crescente. */
    public static List<LocalDate> occurrences(RecurrenceSpec spec, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) return List.of();
        LocalDate last = spec.until() == null || spec.until().isAfter(to) ? to : spec.until();
        LocalDate first = from.isBefore(spec.start()) ? spec.start() : from;
        if (last.isBefore(first)) return List.of();

        List<LocalDate> result = switch (spec.frequency()) {
            case DAILY -> daily(spec, first, last);
            case WEEKLY -> weekly(spec, first, last);
            case MONTHLY -> monthly(spec, first, last);
            case YEARLY -> yearly(spec, first, last);
        };
        result.sort(Comparator.naturalOrder());
        return result;
    }

    public static boolean occursOn(RecurrenceSpec spec, LocalDate date) {
        return occurrences(spec, date, date).contains(date);
    }

    private static List<LocalDate> daily(RecurrenceSpec spec, LocalDate first, LocalDate last) {
        List<LocalDate> out = new ArrayList<>();
        long gap = ChronoUnit.DAYS.between(spec.start(), first);
        long k = gap <= 0 ? 0 : (gap + spec.interval() - 1) / spec.interval();
        for (int guard = 0; guard < SAFETY_LIMIT; guard++, k++) {
            LocalDate d = spec.start().plusDays(k * spec.interval());
            if (d.isAfter(last)) break;
            out.add(d);
        }
        return out;
    }

    private static List<LocalDate> weekly(RecurrenceSpec spec, LocalDate first, LocalDate last) {
        List<DayOfWeek> days = spec.weekdays().isEmpty()
                ? List.of(spec.start().getDayOfWeek())
                : spec.weekdays().stream().sorted().toList();
        LocalDate anchor = spec.start().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        long weeksToFirst = ChronoUnit.WEEKS.between(anchor, first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
        long k = Math.max(0, weeksToFirst / spec.interval() - 1);
        List<LocalDate> out = new ArrayList<>();
        for (int guard = 0; guard < SAFETY_LIMIT; guard++, k++) {
            LocalDate monday = anchor.plusWeeks(k * spec.interval());
            if (monday.isAfter(last)) break;
            for (DayOfWeek day : days) {
                LocalDate d = monday.plusDays(day.getValue() - 1L);
                if (!d.isBefore(first) && !d.isAfter(last) && !d.isBefore(spec.start())) out.add(d);
            }
        }
        return out;
    }

    private static List<LocalDate> monthly(RecurrenceSpec spec, LocalDate first, LocalDate last) {
        YearMonth origin = YearMonth.from(spec.start());
        long monthsToFirst = ChronoUnit.MONTHS.between(origin, YearMonth.from(first));
        long k = Math.max(0, monthsToFirst / spec.interval() - 1);
        List<LocalDate> out = new ArrayList<>();
        for (int guard = 0; guard < SAFETY_LIMIT; guard++, k++) {
            YearMonth month = origin.plusMonths(k * spec.interval());
            if (month.atDay(1).isAfter(last)) break;
            LocalDate d = dayInMonth(spec, month);
            if (!d.isBefore(first) && !d.isAfter(last) && !d.isBefore(spec.start())) out.add(d);
        }
        return out;
    }

    private static LocalDate dayInMonth(RecurrenceSpec spec, YearMonth month) {
        return switch (spec.monthMode()) {
            case LAST_DAY -> month.atEndOfMonth();
            case LAST_BUSINESS_DAY -> lastBusinessDay(month);
            case DAY_OF_MONTH -> {
                int wanted = spec.monthDay() != null ? spec.monthDay() : spec.start().getDayOfMonth();
                yield month.atDay(Math.min(wanted, month.lengthOfMonth()));
            }
        };
    }

    /** Último dia útil do mês considerando só fins de semana (feriados ficam fora do escopo, ver ADR-005). */
    public static LocalDate lastBusinessDay(YearMonth month) {
        LocalDate d = month.atEndOfMonth();
        while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) d = d.minusDays(1);
        return d;
    }

    private static List<LocalDate> yearly(RecurrenceSpec spec, LocalDate first, LocalDate last) {
        List<LocalDate> out = new ArrayList<>();
        int startYear = spec.start().getYear();
        long k = Math.max(0, (first.getYear() - startYear) / spec.interval() - 1);
        for (int guard = 0; guard < SAFETY_LIMIT; guard++, k++) {
            int year = (int) (startYear + k * spec.interval());
            if (year > last.getYear()) break;
            YearMonth month = YearMonth.of(year, spec.start().getMonth());
            LocalDate d = month.atDay(Math.min(spec.start().getDayOfMonth(), month.lengthOfMonth()));
            if (!d.isBefore(first) && !d.isAfter(last) && !d.isBefore(spec.start())) out.add(d);
        }
        return out;
    }
}
