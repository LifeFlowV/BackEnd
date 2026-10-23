package br.com.lifeflow.task;

/** O atraso NÃO é um status: é derivado de data e estado (uma tarefa pendente nunca vira "atrasada" no banco). */
public enum TaskStatus { PENDING, IN_PROGRESS, DONE, CANCELED }
