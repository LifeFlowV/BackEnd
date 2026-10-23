package br.com.lifeflow.common.exception;

/** Violação de regra de negócio (HTTP 422). O campo é opcional e vira erro de formulário no frontend. */
public class BusinessRuleException extends RuntimeException {
    private final String field;

    public BusinessRuleException(String message) {
        this(message, null);
    }

    public BusinessRuleException(String message, String field) {
        super(message);
        this.field = field;
    }

    public String getField() { return field; }
}
