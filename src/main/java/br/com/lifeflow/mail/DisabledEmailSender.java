package br.com.lifeflow.mail;

class DisabledEmailSender implements EmailSender {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        throw new IllegalStateException("Envio de e-mail não configurado.");
    }
}
