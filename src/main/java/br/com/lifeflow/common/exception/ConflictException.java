package br.com.lifeflow.common.exception;

/** Conflito com dado existente, por exemplo nome duplicado (HTTP 409). */
public class ConflictException extends RuntimeException {
    private final String field;

    public ConflictException(String message, String field) {
        super(message);
        this.field = field;
    }

    public String getField() { return field; }
}
