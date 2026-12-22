package br.com.lifeflow.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Só para desenvolvimento: escreve o e-mail no log em vez de enviar. Recusado no perfil de produção. */
class LogEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LogEmailSender.class);

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        log.info("E-mail (não enviado, MAIL_PROVIDER=log) para {}: {}\n{}", to, subject, text);
    }
}
