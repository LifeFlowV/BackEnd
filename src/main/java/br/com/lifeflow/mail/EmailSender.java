package br.com.lifeflow.mail;

/** Envio de e-mails transacionais. */
public interface EmailSender {

    /** Falso quando nenhum provedor está configurado; nesse caso {@link #send} não deve ser chamado. */
    boolean isEnabled();

    void send(String to, String subject, String text, String html);
}
