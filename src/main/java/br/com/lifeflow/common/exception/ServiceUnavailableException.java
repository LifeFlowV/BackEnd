package br.com.lifeflow.common.exception;

/** Recurso que depende de configuração ainda ausente no servidor (HTTP 503). */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
