package br.com.lifeflow.recurrence;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import br.com.lifeflow.recurrence.domain.Frequency;
import br.com.lifeflow.recurrence.domain.MonthMode;
import br.com.lifeflow.recurrence.domain.RecurrenceSpec;
import jakarta.persistence.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "recurrence_rule")
public class RecurrenceRule extends UserOwnedEntity {

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) private Frequency frequency;
    @Column(name = "interval_n", nullable = false) private int intervalN = 1;
    @Column(length = 40) private String weekdays;
    @Enumerated(EnumType.STRING) @Column(name = "month_mode", nullable = false, length = 20) private MonthMode monthMode = MonthMode.DAY_OF_MONTH;
    @Column(name = "month_day") private Integer monthDay;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "until_date") private LocalDate untilDate;

    protected RecurrenceRule() { }

    public RecurrenceRule(UUID userId) { super(userId); }

    public void set(Frequency frequency, int intervalN, Set<DayOfWeek> days, MonthMode monthMode, Integer monthDay, LocalDate start, LocalDate until) {
        this.frequency = frequency;
        this.intervalN = intervalN;
        this.weekdays = days == null || days.isEmpty() ? null : days.stream().sorted().map(DayOfWeek::name).collect(Collectors.joining(","));
        this.monthMode = monthMode == null ? MonthMode.DAY_OF_MONTH : monthMode;
        this.monthDay = monthDay;
        this.startDate = start;
        this.untilDate = until;
    }

    public Set<DayOfWeek> weekdaySet() {
        if (weekdays == null || weekdays.isBlank()) return EnumSet.noneOf(DayOfWeek.class);
        return Arrays.stream(weekdays.split(",")).map(DayOfWeek::valueOf).collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
    }

    /** Regra de domínio; nulo quando a série já terminou antes de começar (sem ocorrências). */
    public RecurrenceSpec toSpec() {
        if (untilDate != null && untilDate.isBefore(startDate)) return null;
        return new RecurrenceSpec(frequency, intervalN, weekdaySet(), monthMode, monthDay, startDate, untilDate);
    }

    public Frequency getFrequency() { return frequency; }
    public int getIntervalN() { return intervalN; }
    public MonthMode getMonthMode() { return monthMode; }
    public Integer getMonthDay() { return monthDay; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getUntilDate() { return untilDate; }
    public void setUntilDate(LocalDate untilDate) { this.untilDate = untilDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
}
