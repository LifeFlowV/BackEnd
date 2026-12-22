package br.com.lifeflow.event;

import java.time.LocalDate;
import java.time.LocalTime;

/** O que uma agenda de fora sabe sobre um compromisso. */
public record ExternalEvent(String title, String description, LocalDate date, LocalTime startTime, LocalTime endTime,
                            boolean allDay, String location) { }
