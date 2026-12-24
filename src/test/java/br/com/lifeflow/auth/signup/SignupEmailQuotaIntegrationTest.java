package br.com.lifeflow.auth.signup;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import br.com.lifeflow.mail.EmailSender;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test",
        "lifeflow.mail.from=dono@exemplo.test",
        "lifeflow.signup.email-async=false",
        "lifeflow.signup.max-emails-per-day=5"
})
class SignupEmailQuotaIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    private EmailSender emailSender;
    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions register(String email) throws Exception {
        return mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("name", "Teste", "email", email, "password", "senhaSegura1"))));
    }

    @Test
    void cotaDoDiaAvisaODonoEDepoisRecusaNovosCadastros() throws Exception {
        when(emailSender.isEnabled()).thenReturn(true);
        jdbc.update("delete from pending_signup");

        for (int i = 0; i < 5; i++) register("q-" + UUID.randomUUID() + "@exemplo.com").andExpect(status().isAccepted());
        register("q-" + UUID.randomUUID() + "@exemplo.com").andExpect(status().isTooManyRequests());

        verify(emailSender, times(1)).send(eq("dono@exemplo.test"), anyString(), anyString(), anyString());
        jdbc.update("delete from pending_signup");
    }
}
