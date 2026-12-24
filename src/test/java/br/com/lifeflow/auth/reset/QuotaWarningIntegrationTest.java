package br.com.lifeflow.auth.reset;

import br.com.lifeflow.AbstractIntegrationTest;
import br.com.lifeflow.mail.EmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test/",
        "lifeflow.mail.from=dono@exemplo.test",
        "lifeflow.password-reset.async=false",
        "lifeflow.signup.confirm-email=false",   // cadastro direto; a confirmação tem os próprios testes
        "lifeflow.password-reset.max-per-day=5"
})
class QuotaWarningIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    private EmailSender emailSender;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void quemCuidaDoAppEAvisadoUmaVezQuandoACotaEstaAcabando() throws Exception {
        when(emailSender.isEnabled()).thenReturn(true);
        jdbc.update("delete from password_reset_token");   // o total do dia é global
        for (int i = 0; i < 5; i++) {
            String email = "u-" + UUID.randomUUID() + "@exemplo.com";
            mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(Map.of("name", "T", "email", email, "password", "senhaSegura1"))));
            mvc.perform(post("/api/auth/password/forgot").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(Map.of("email", email))));
        }

        verify(emailSender, times(1)).send(eq("dono@exemplo.test"), anyString(), anyString(), anyString());
    }
}
