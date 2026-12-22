package br.com.lifeflow.mail;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class MailConfigTest {

    private final MailConfig config = new MailConfig();

    private EmailSender sender(MockEnvironment env, String provider, String from, String key) {
        return config.emailSender(env, provider, from, "LifeFlow", key);
    }

    @Test
    void semProvedorOEnvioFicaDesativado() {
        assertFalse(sender(new MockEnvironment(), "none", "", "").isEnabled());
        assertFalse(sender(new MockEnvironment(), "outro", "", "").isEnabled());
    }

    @Test
    void brevoExigeChaveERemetente() {
        assertFalse(sender(new MockEnvironment(), "brevo", "", "chave").isEnabled());
        assertFalse(sender(new MockEnvironment(), "brevo", "a@exemplo.com", "").isEnabled());
        assertTrue(sender(new MockEnvironment(), "brevo", "a@exemplo.com", "chave").isEnabled());
    }

    @Test
    void envioPeloLogERecusadoEmProducao() {
        assertTrue(sender(new MockEnvironment(), "log", "", "").isEnabled());
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertFalse(sender(prod, "log", "", "").isEnabled());
    }
}
