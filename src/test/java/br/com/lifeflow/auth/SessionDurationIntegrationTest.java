package br.com.lifeflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

/** O login vale por 7 dias sem uso; sair, trocar a senha e excluir a conta continuam encerrando na hora. */
class SessionDurationIntegrationTest extends AbstractIntegrationTest {

    private static final int SEVEN_DAYS = (int) Duration.ofDays(7).toSeconds();

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void entrarGravaCookieESessaoDeSeteDias() throws Exception {
        String email = "s-" + UUID.randomUUID() + "@exemplo.com";
        var result = mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("name", "Teste", "email", email, "password", "senhaSegura1"))))
                .andReturn();

        assertThat(result.getResponse().getCookie("LIFEFLOW_SESSION").getMaxAge()).isEqualTo(SEVEN_DAYS);
        assertThat(jdbc.queryForObject("select max_inactive_interval from spring_session where principal_name = ?",
                Integer.class, email)).isEqualTo(SEVEN_DAYS);
    }

    @Test
    void usarOAppRenovaOCookie() throws Exception {
        MockHttpSession session = newUserSession();

        Cookie renewed = getAs(session, "/api/auth/me").andExpect(status().isOk())
                .andReturn().getResponse().getCookie("LIFEFLOW_SESSION");

        assertThat(renewed).isNotNull();
        assertThat(renewed.getMaxAge()).isEqualTo(SEVEN_DAYS);
        assertThat(renewed.getValue()).isEqualTo(sessionCookie(session).getValue());
    }

    /** Senão cada visita sem login deixaria uma sessão guardada por 7 dias no banco. */
    @Test
    void pedidoSemLoginNaoCriaSessao() throws Exception {
        // O csrf() no GET evita que o repositório de teste do Spring Security crie uma sessão por conta própria.
        var response = mvc.perform(get("/api/auth/me").with(csrf())).andExpect(status().isUnauthorized())
                .andReturn().getResponse();

        assertThat(response.getCookie("LIFEFLOW_SESSION")).isNull();
    }

    @Test
    void sairApagaOCookieNoAparelhoEASessaoNoServidor() throws Exception {
        MockHttpSession session = newUserSession();

        var headers = postAs(session, "/api/auth/logout", null).andExpect(status().isNoContent())
                .andReturn().getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("LIFEFLOW_SESSION=")).toList();

        // O navegador fica com o último cabeçalho: precisa ser o que apaga.
        assertThat(headers).isNotEmpty();
        assertThat(headers.get(headers.size() - 1)).contains("Max-Age=0");
        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void valeAposSeisDiasParadoENaoValeAposSete() throws Exception {
        MockHttpSession session = newUserSession();

        idleFor(session, Duration.ofDays(6));
        getAs(session, "/api/auth/me").andExpect(status().isOk());

        idleFor(session, Duration.ofDays(7).plusMinutes(1));
        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    /** Uma atualização do servidor pode mudar o formato do que foi gravado; a pessoa só precisa entrar de novo. */
    @Test
    void sessaoGravadaQueNaoPodeSerLidaPedeLoginDeNovo() throws Exception {
        MockHttpSession session = newUserSession();
        assertThat(jdbc.update("update spring_session_attributes set attribute_bytes = decode('aced000500', 'hex') "
                + "where session_primary_id = (select primary_id from spring_session where session_id = ?)", storedId(session)))
                .isPositive();

        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    private void idleFor(MockHttpSession session, Duration idle) {
        long lastAccess = System.currentTimeMillis() - idle.toMillis();
        assertThat(jdbc.update("update spring_session set last_access_time = ?, expiry_time = ? where session_id = ?",
                lastAccess, lastAccess + Duration.ofDays(7).toMillis(), storedId(session))).isOne();
    }

    /** O cookie leva o id em Base64. */
    private String storedId(MockHttpSession session) {
        return new String(Base64.getDecoder().decode(session.getId()), StandardCharsets.UTF_8);
    }
}
