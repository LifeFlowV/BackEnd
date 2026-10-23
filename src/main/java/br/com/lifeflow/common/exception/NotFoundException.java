package br.com.lifeflow.common.exception;

/** Também usada quando o registro existe mas pertence a outro usuário (não revela a existência). */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
