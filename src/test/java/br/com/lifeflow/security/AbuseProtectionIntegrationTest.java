package br.com.lifeflow.security;

import br.com.lifeflow.AbstractIntegrationTest;
import br.com.lifeflow.mail.EmailSender;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Abusos que um estranho consegue tentar sem entrar. "client" é o endereço informado no X-Forwarded-For, que quem
 * chama o servidor direto pode forjar; "network" é o CF-Connecting-IP, escrito pela borda do provedor.
 */
@TestPropertySource(properties = {
        "lifeflow.app.base-url=https://app.exemplo.test/",
        "lifeflow.password-reset.async=false",
        "lifeflow.signup.confirm-email=false",   // cadastro direto; a confirmação tem os próprios testes
        "lifeflow.signup.max-per-client-per-hour=3",
        "lifeflow.signup.max-per-network-per-hour=6",
        "lifeflow.signup.max-per-day=100000",
        "lifeflow.security.max-failures-per-client=8",
        "lifeflow.security.max-failures-per-network=30",
        "lifeflow.password-reset.max-requests-per-origin-per-hour=4",
        "lifeflow.password-reset.max-requests-per-origin-per-day=6",
        "lifeflow.password-reset.max-requests-per-network-per-hour=9",
        "lifeflow.password-reset.max-requests-per-network-per-day=50",
        "lifeflow.password-reset.max-per-user-per-hour=100",
        "lifeflow.password-reset.max-per-user-per-day=5",
        "lifeflow.password-reset.max-per-day=100000"
})
class AbuseProtectionIntegrationTest extends AbstractIntegrationTest {

    private static final AtomicInteger ADDRESS = new AtomicInteger();

    @MockitoBean
    private EmailSender emailSender;

    @BeforeEach
    void enableEmail() {
        when(emailSender.isEnabled()).thenReturn(true);
    }

    /** Endereço que nenhum outro teste usa: os contadores ficam na memória do servidor. */
    private static String address() {
        int n = ADDRESS.incrementAndGet();
        return "172.20." + (n / 250) + "." + (n % 250 + 1);
    }

    private static String email() {
        return "u-" + UUID.randomUUID() + "@exemplo.com";
    }

    private MockHttpServletResponse call(String url, Object body, String client, String network, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body))
                .with(r -> {
                    r.setRemoteAddr(client);
                    return r;
                })
                .header("CF-Connecting-IP", network);
        if (cookies.length > 0) request.cookie(cookies);
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse register(String email, String client, String network) throws Exception {
        return call("/api/auth/register", Map.of("name", "Teste", "email", email, "password", "senhaSegura1"), client, network);
    }

    private String newAccount() throws Exception {
        String email = email();
        assertThat(register(email, address(), address()).getStatus()).isEqualTo(201);
        return email;
    }

    private MockHttpServletResponse login(String email, String password, String client, String network, Cookie... cookies) throws Exception {
        return call("/api/auth/login", Map.of("email", email, "password", password), client, network, cookies);
    }

    // ---------- bloqueio de conta alheia ----------

    @Test
    void umaRedeSoNaoBloqueiaAContaAlheiaMesmoForjandoOEndereco() throws Exception {
        String email = newAccount();
        String attacker = address();
        for (int i = 0; i < 40; i++) login(email, "errada123", address(), attacker);

        assertThat(login(email, "senhaSegura1", address(), address()).getStatus()).isEqualTo(200);
    }

    @Test
    void oAparelhoQueJaEntrouContinuaEntrandoEnquantoAContaEstaSobAtaque() throws Exception {
        String email = newAccount();
        Cookie device = login(email, "senhaSegura1", address(), address()).getCookie("LIFEFLOW_DEVICE");
        assertThat(device).isNotNull();
        assertThat(device.isHttpOnly()).isTrue();
        for (int i = 0; i < 25; i++) login(email, "errada123", address(), address());

        assertThat(login(email, "senhaSegura1", address(), address()).getStatus()).isEqualTo(429);
        assertThat(login(email, "senhaSegura1", address(), address(), device).getStatus()).isEqualTo(200);
    }

    @Test
    void oAparelhoConhecidoTambemTemLimiteDeSenhaErrada() throws Exception {
        String email = newAccount();
        Cookie device = login(email, "senhaSegura1", address(), address()).getCookie("LIFEFLOW_DEVICE");
        assertThat(device).isNotNull();
        for (int i = 0; i < 5; i++) {
            assertThat(login(email, "errada123", address(), address(), device).getStatus()).isEqualTo(401);
        }
        assertThat(login(email, "senhaSegura1", address(), address(), device).getStatus()).isEqualTo(429);
    }

    @Test
    void aparelhoDeOutraContaOuCookieInventadoNaoFuraOBloqueio() throws Exception {
        String victim = newAccount();
        String attacker = newAccount();
        Cookie other = login(attacker, "senhaSegura1", address(), address()).getCookie("LIFEFLOW_DEVICE");
        assertThat(other).isNotNull();
        for (int i = 0; i < 20; i++) login(victim, "errada123", address(), address());

        assertThat(login(victim, "senhaSegura1", address(), address(), other).getStatus()).isEqualTo(429);
        assertThat(login(victim, "senhaSegura1", address(), address(), new Cookie("LIFEFLOW_DEVICE", "v1.1.a.b")).getStatus())
                .isEqualTo(429);
    }

    // ---------- muitas contas a partir do mesmo lugar ----------

    @Test
    void senhasErradasEmContasDiferentesTambemContam() throws Exception {
        String client = address();
        String network = address();
        for (int i = 0; i < 8; i++) assertThat(login(email(), "errada123", client, network).getStatus()).isEqualTo(401);

        assertThat(login(email(), "errada123", client, network).getStatus()).isEqualTo(429);
    }

    @Test
    void cadastrosTemLimitePorEndereco() throws Exception {
        String client = address();
        String network = address();
        for (int i = 0; i < 3; i++) assertThat(register(email(), client, network).getStatus()).isEqualTo(201);

        MockHttpServletResponse refused = register(email(), client, network);
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isNotNull();
    }

    @Test
    void forjarOEnderecoNaoPassaDoLimiteDeCadastrosDaRede() throws Exception {
        String network = address();
        for (int i = 0; i < 6; i++) assertThat(register(email(), address(), network).getStatus()).isEqualTo(201);

        assertThat(register(email(), address(), network).getStatus()).isEqualTo(429);
    }

    @Test
    void quemInsisteDepoisDeBarradoNaoGastaACotaDosOutrosNaMesmaRede() throws Exception {
        String insistent = address();
        String network = address();
        for (int i = 0; i < 20; i++) register(email(), insistent, network);

        assertThat(register(email(), address(), network).getStatus()).isEqualTo(201);
    }

    // ---------- e-mails de recuperação ----------

    private int forgot(String email, String client, String network) throws Exception {
        return call("/api/auth/password/forgot", Map.of("email", email), client, network).getStatus();
    }

    @Test
    void cadaContaRecebeNoMaximoCincoEmailsPorDia() throws Exception {
        String email = newAccount();
        for (int i = 0; i < 8; i++) assertThat(forgot(email, address(), address())).isEqualTo(202);

        verify(emailSender, times(5)).send(eq(email), anyString(), anyString(), anyString());
    }

    @Test
    void forjarOEnderecoNaoPassaDoLimiteDePedidosDaRede() throws Exception {
        String network = address();
        for (int i = 0; i < 9; i++) assertThat(forgot(email(), address(), network)).isEqualTo(202);

        assertThat(forgot(email(), address(), network)).isEqualTo(429);
    }
}
