package br.com.lifeflow.calendar.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Item do calendário. Cada item preserva tipo, origem ({@code sourceId}) e vínculo com a entidade real: o calendário
 * nunca cria uma segunda obrigação. {@code id} é estável (inclui a data nas ocorrências de séries).
 * Tipos: TASK, EVENT, BILL (transação planejada), RECURRING_BILL, DEBT_INSTALLMENT, INVOICE_DUE,
 * GOAL (meta de economia no dia do prazo).
 */
public record CalendarItem(String id, String type, UUID sourceId, String title, LocalDate date, LocalTime startTime, LocalTime endTime,
                           boolean allDay, String status, boolean done, BigDecimal amount, String direction, boolean recurring,
                           LocalDate occurrenceDate, boolean conflict, String priority, String location, boolean overdue,
                           UUID categoryId, boolean editable) { }
