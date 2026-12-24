package br.com.lifeflow.auth.reset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import br.com.lifeflow.mail.EmailSender;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test/",
        "lifeflow.password-reset.async=false",
        "lifeflow.signup.confirm-email=false",   // cadastro direto; a confirmação tem os próprios testes
        "lifeflow.password-reset.max-requests-per-origin-per-hour=5",
        "lifeflow.password-reset.max-per-day=100000"
})
class PasswordResetIntegrationTest extends AbstractIntegrationTest {

    private static final Pattern LINK = Pattern.compile("https://app\\.exemplo\\.test/redefinir-senha#token=([A-Za-z0-9_-]+)");

    @MockitoBean
    private EmailSender emailSender;
    @Autowired
    private JdbcTemplate jdbc;

    private final String origin = "origem-" + UUID.randomUUID();

    @BeforeEach
    void enableEmail() {
        when(emailSender.isEnabled()).thenReturn(true);
    }

    private static RequestPostProcessor from(String remoteAddr) {
        return request -> {
            request.setRemoteAddr(remoteAddr);
            return request;
        };
    }

    private static String uniqueEmail() {
        return "u-" + UUID.randomUUID() + "@exemplo.com";
    }

    private ResultActions call(String url, Object body) throws Exception {
        return mvc.perform(post(url).with(csrf()).with(from(origin))
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)));
    }

    private MockHttpSession register(String email) throws Exception {
        return sessionFrom(call("/api/auth/register", Map.of("name", "Teste", "email", email, "password", "senhaSegura1"))
                .andExpect(status().isCreated()).andReturn());
    }

    private ResultActions login(String email, String password) throws Exception {
        return call("/api/auth/login", Map.of("email", email, "password", password));
    }

    private ResultActions reset(String token, String password) throws Exception {
        return call("/api/auth/password/reset", Map.of("token", token, "newPassword", password));
    }

    private String requestToken(String email) throws Exception {
        clearInvocations(emailSender);
        call("/api/auth/password/forgot", Map.of("email", email)).andExpect(status().isAccepted());
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq(email), anyString(), text.capture(), anyString());
        Matcher matcher = LINK.matcher(text.getValue());
        assertTrue(matcher.find(), "o e-mail deve trazer o link do site configurado");
        return matcher.group(1);
    }

    @Test
    void redefinirTrocaASenhaEEncerraAsSessoesAbertas() throws Exception {
        String email = uniqueEmail();
        MockHttpSession oldSession = register(email);
        String token = requestToken(email);

        reset(token, "outraSenha2").andExpect(status().isNoContent());

        getAs(oldSession, "/api/auth/me").andExpect(status().isUnauthorized());
        login(email, "senhaSegura1").andExpect(status().isUnauthorized());
        login(email, "outraSenha2").andExpect(status().isOk());
    }

    @Test
    void redefinirEstandoLogadoNaPropriaContaEncerraTambemASessaoAtual() throws Exception {
        String email = uniqueEmail();
        MockHttpSession session = register(email);
        String token = requestToken(email);

        postAs(session, "/api/auth/password/reset", Map.of("token", token, "newPassword", "outraSenha2"))
                .andExpect(status().isNoContent());

        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void oLinkSoFuncionaUmaVezEInvalidaOsOutros() throws Exception {
        String email = uniqueEmail();
        register(email);
        String first = requestToken(email);
        String second = requestToken(email);

        reset(second, "outraSenha2").andExpect(status().isNoContent());

        reset(second, "maisUma333").andExpect(status().isUnprocessableContent());
        reset(first, "maisUma333").andExpect(status().isUnprocessableContent());
        login(email, "outraSenha2").andExpect(status().isOk());
    }

    @Test
    void linkVencidoOuInventadoERecusado() throws Exception {
        String email = uniqueEmail();
        register(email);
        String token = requestToken(email);
        jdbc.update("update password_reset_token set expires_at = now() - interval '1 minute' "
                + "where user_id = (select id from app_user where email = ?)", email);

        reset(token, "outraSenha2").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Este link é inválido ou expirou. Peça um novo."));
        reset("token-inventado", "outraSenha2").andExpect(status().isUnprocessableContent());
        login(email, "senhaSegura1").andExpect(status().isOk());
    }

    @Test
    void oBancoGuardaSoOHashDoToken() throws Exception {
        String email = uniqueEmail();
        register(email);
        String token = requestToken(email);

        String stored = jdbc.queryForObject("select token_hash from password_reset_token t join app_user u on u.id = t.user_id "
                + "where u.email = ?", String.class, email);
        assertNotEquals(token, stored);
        assertEquals(64, stored.length());
    }

    @Test
    void senhaFracaNaoGastaOLink() throws Exception {
        String email = uniqueEmail();
        register(email);
        String token = requestToken(email);

        reset(token, "curta1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.newPassword").exists());
        reset(token, "á".repeat(40) + "1a").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.newPassword").exists());
        reset(token, "outraSenha2").andExpect(status().isNoContent());
    }

    @Test
    void emailSemContaRespondeIgualENaoEnviaNada() throws Exception {
        call("/api/auth/password/forgot", Map.of("email", uniqueEmail())).andExpect(status().isAccepted());
        verify(emailSender, never()).send(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void falhaNoEnvioNaoMudaAResposta() throws Exception {
        String email = uniqueEmail();
        register(email);
        doThrow(new IllegalStateException("provedor fora do ar")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());

        call("/api/auth/password/forgot", Map.of("email", email)).andExpect(status().isAccepted());
    }

    @Test
    void cadaContaRecebeNoMaximoTresEmailsPorHora() throws Exception {
        String email = uniqueEmail();
        register(email);
        for (int i = 0; i < 4; i++) {
            call("/api/auth/password/forgot", Map.of("email", email)).andExpect(status().isAccepted());
        }
        verify(emailSender, times(3)).send(eq(email), anyString(), anyString(), anyString());
    }

    @Test
    void muitosPedidosDaMesmaOrigemRecebem429() throws Exception {
        for (int i = 0; i < 5; i++) {
            call("/api/auth/password/forgot", Map.of("email", uniqueEmail())).andExpect(status().isAccepted());
        }
        call("/api/auth/password/forgot", Map.of("email", uniqueEmail()))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
    }

    @Test
    void redefinirLiberaUmLoginBloqueado() throws Exception {
        String email = uniqueEmail();
        register(email);
        for (int i = 0; i < 5; i++) login(email, "errada123").andExpect(status().isUnauthorized());
        login(email, "senhaSegura1").andExpect(status().isTooManyRequests());

        reset(requestToken(email), "outraSenha2").andExpect(status().isNoContent());

        login(email, "outraSenha2").andExpect(status().isOk());
    }

    @Test
    void trocarASenhaNasConfiguracoesInvalidaLinksPendentes() throws Exception {
        String email = uniqueEmail();
        MockHttpSession session = register(email);
        String token = requestToken(email);

        postAs(session, "/api/auth/password", Map.of("currentPassword", "senhaSegura1", "newPassword", "outraSenha2"))
                .andExpect(status().isNoContent());

        reset(token, "maisUma333").andExpect(status().isUnprocessableContent());
    }

    @Test
    void pedidoSemTokenCsrfERecusado() throws Exception {
        mvc.perform(post("/api/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("email", uniqueEmail())))).andExpect(status().isForbidden());
    }
}
