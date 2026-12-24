package br.com.lifeflow.auth.signup;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import br.com.lifeflow.mail.EmailSender;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** A saída de emergência: se o envio de e-mail tiver problema, dá para voltar ao cadastro direto sem mudar o código. */
@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test",
        "lifeflow.signup.confirm-email=false"
})
class SignupConfirmationDisabledIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    private EmailSender emailSender;

    @Test
    void comAConfirmacaoDesligadaOCadastroCriaAContaNaHora() throws Exception {
        when(emailSender.isEnabled()).thenReturn(true);

        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("name", "Teste",
                                "email", "d-" + UUID.randomUUID() + "@exemplo.com", "password", "senhaSegura1"))))
                .andExpect(status().isCreated());
    }
}
