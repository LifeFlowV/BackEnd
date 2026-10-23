package br.com.lifeflow.transaction.dto;

import java.time.LocalDate;

/** Data de liquidação/estorno; nula = hoje. */
public record SettleRequest(LocalDate date) { }
