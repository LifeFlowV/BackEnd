package br.com.lifeflow.auth.signup;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test/",
        "lifeflow.signup.email-async=false",
        "lifeflow.signup.max-emails-per-day=100000"
})
class SignupConfirmationIntegrationTest extends AbstractIntegrationTest {

    private static final Pattern LINK = Pattern.compile("https://app\\.exemplo\\.test/confirmar-email#token=([A-Za-z0-9_-]+)");

    @MockitoBean
    private EmailSender emailSender;
    @Autowired
    private JdbcTemplate jdbc;

    private final String origin = "origem-" + UUID.randomUUID();

    @BeforeEach
    void enableEmail() {
        when(emailSender.isEnabled()).thenReturn(true);
    }

    private static String uniqueEmail() {
        return "u-" + UUID.randomUUID() + "@exemplo.com";
    }

    private ResultActions call(String url, Object body, String from) throws Exception {
        return mvc.perform(post(url).with(csrf()).with(request -> {
            request.setRemoteAddr(from);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)));
    }

    private ResultActions register(String email, String password) throws Exception {
        return call("/api/auth/register", Map.of("name", "Teste", "email", email, "password", password), origin);
    }

    private ResultActions confirm(String token, String password) throws Exception {
        return call("/api/auth/register/confirm", Map.of("token", token, "password", password), origin);
    }

    private ResultActions login(String email, String password) throws Exception {
        return call("/api/auth/login", Map.of("email", email, "password", password), origin);
    }

    /** Cadastra e devolve o texto do e-mail enviado. */
    private String registerAndReadEmail(String email, String password) throws Exception {
        clearInvocations(emailSender);
        register(email, password).andExpect(status().isAccepted());
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq(email.toLowerCase()), anyString(), text.capture(), anyString());
        return text.getValue();
    }

    private static String tokenIn(String text) {
        Matcher matcher = LINK.matcher(text);
        assertTrue(matcher.find(), "o e-mail deve trazer o link de confirmação do site configurado");
        return matcher.group(1);
    }

    private String requestToken(String email, String password) throws Exception {
        return tokenIn(registerAndReadEmail(email, password));
    }

    private int accounts(String email) {
        return jdbc.queryForObject("select count(*) from app_user where lower(email) = lower(?)", Integer.class, email);
    }

    @Test
    void cadastroNaoCriaContaAntesDeConfirmar() throws Exception {
        String email = uniqueEmail();

        register(email, "senhaSegura1").andExpect(status().isAccepted()).andExpect(content().string(""));

        assertEquals(0, accounts(email));
        login(email, "senhaSegura1").andExpect(status().isUnauthorized());
    }

    @Test
    void confirmarComASenhaDoCadastroCriaAContaEJaEntra() throws Exception {
        String email = uniqueEmail();
        String token = requestToken(email, "senhaSegura1");

        MockHttpSession session = sessionFrom(confirm(token, "senhaSegura1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.name").value("Teste"))
                .andReturn());

        getAs(session, "/api/auth/me").andExpect(status().isOk());
        getAs(session, "/api/categories").andExpect(status().isOk()).andExpect(jsonPath("$[0]").exists());
        login(email, "senhaSegura1").andExpect(status().isOk());
    }

    @Test
    void senhaDiferenteNaoConfirmaEOLinkContinuaValendo() throws Exception {
        String email = uniqueEmail();
        String token = requestToken(email, "senhaSegura1");

        confirm(token, "outraSenha2").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.password").exists());
        assertEquals(0, accounts(email));

        confirm(token, "senhaSegura1").andExpect(status().isCreated());
    }

    @Test
    void quemSoCadastrouOEmailDeOutraPessoaNaoConsegueAConta() throws Exception {
        String email = uniqueEmail();
        String intruderToken = requestToken(email, "senhaDoIntruso1");
        String ownerToken = requestToken(email, "senhaDaDona1");

        confirm(intruderToken, "senhaDaDona1").andExpect(status().isUnprocessableContent());
        confirm(ownerToken, "senhaDaDona1").andExpect(status().isCreated());

        confirm(intruderToken, "senhaDoIntruso1").andExpect(status().isUnprocessableContent());
        login(email, "senhaDoIntruso1").andExpect(status().isUnauthorized());
        assertEquals(1, accounts(email));
    }

    @Test
    void oLinkSoFuncionaUmaVez() throws Exception {
        String token = requestToken(uniqueEmail(), "senhaSegura1");

        confirm(token, "senhaSegura1").andExpect(status().isCreated());

        confirm(token, "senhaSegura1").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void linkVencidoNaoConfirma() throws Exception {
        String email = uniqueEmail();
        String token = requestToken(email, "senhaSegura1");
        jdbc.update("update pending_signup set expires_at = now() - interval '1 minute' where email = ?", email);

        confirm(token, "senhaSegura1").andExpect(status().isUnprocessableContent());
        assertEquals(0, accounts(email));
    }

    @Test
    void emailQueJaTemContaRecebeAMesmaRespostaEUmAvisoSemLinkDeConfirmacao() throws Exception {
        String email = uniqueEmail();
        confirm(requestToken(email, "senhaSegura1"), "senhaSegura1").andExpect(status().isCreated());
        clearInvocations(emailSender);

        register(email, "outraSenha2").andExpect(status().isAccepted()).andExpect(content().string(""));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq(email), anyString(), text.capture(), anyString());
        assertFalse(LINK.matcher(text.getValue()).find());
        assertTrue(text.getValue().contains("https://app.exemplo.test/esqueci-senha"));
        login(email, "senhaSegura1").andExpect(status().isOk());
        login(email, "outraSenha2").andExpect(status().isUnauthorized());
        assertEquals(0, (int) jdbc.queryForObject(
                "select count(*) from pending_signup where email = ? and used_at is null and password_hash is not null", Integer.class, email));
    }

    @Test
    void oEmailNaoRepeteONomeDigitado() throws Exception {
        String email = uniqueEmail();
        clearInvocations(emailSender);
        call("/api/auth/register", Map.of("name", "Ganhe um prêmio em golpe.test", "email", email, "password", "senhaSegura1"), origin)
                .andExpect(status().isAccepted());
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq(email), anyString(), text.capture(), html.capture());

        assertFalse(text.getValue().contains("golpe.test"));
        assertFalse(html.getValue().contains("golpe.test"));
    }

    @Test
    void oMesmoEmailRecebeNoMaximoTresMensagensPorHora() throws Exception {
        String email = uniqueEmail();
        clearInvocations(emailSender);

        for (int i = 0; i < 5; i++) register(email, "senhaSegura1").andExpect(status().isAccepted());

        verify(emailSender, times(3)).send(eq(email), anyString(), anyString(), anyString());
    }

    @Test
    void maiusculasNoEmailNaoCriamOutraConta() throws Exception {
        String email = uniqueEmail();
        String token = tokenIn(registerAndReadEmail(email.toUpperCase(), "senhaSegura1"));

        confirm(token, "senhaSegura1").andExpect(status().isCreated()).andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void confirmacaoTemLimiteDeTentativasPorOrigem() throws Exception {
        for (int i = 0; i < 10; i++) confirm("token-que-nao-existe", "senhaSegura1").andExpect(status().isUnprocessableContent());

        confirm("token-que-nao-existe", "senhaSegura1").andExpect(status().isTooManyRequests());
    }

    @Test
    void falhaNoEnvioNaoMudaARespostaDoCadastro() throws Exception {
        doThrow(new IllegalStateException("fora do ar")).when(emailSender).send(anyString(), anyString(), anyString(), anyString());

        register(uniqueEmail(), "senhaSegura1").andExpect(status().isAccepted());
    }
}
