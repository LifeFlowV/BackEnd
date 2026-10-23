package br.com.lifeflow.auth;

public class EmailAlreadyUsedException extends RuntimeException {
    public EmailAlreadyUsedException() {
        super("Já existe uma conta com este e-mail.");
    }
}
