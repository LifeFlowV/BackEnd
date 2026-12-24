package br.com.lifeflow.auth;

import br.com.lifeflow.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.serializer.support.SerializingConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** O login acaba 90 dias depois de entrar, mesmo com uso, e dá para sair de todos os aparelhos. */
class SessionLifetimeIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    /** O cookie é o id da sessão em base64. */
    private static String sessionId(MockHttpSession session) {
        return new String(Base64.getDecoder().decode(session.getId()), StandardCharsets.UTF_8);
    }

    private void loggedInSince(MockHttpSession session, Instant when) {
        int changed = jdbc.update("update spring_session_attributes set attribute_bytes = ? where attribute_name = 'loginAt' "
                        + "and session_primary_id = (select primary_id from spring_session where session_id = ?)",
                new SerializingConverter().convert(when.toEpochMilli()), sessionId(session));
        assertThat(changed).isEqualTo(1);
    }

    @Test
    void depoisDe90DiasPedeLoginDeNovoMesmoComUso() throws Exception {
        MockHttpSession session = newUserSession();
        loggedInSince(session, Instant.now().minus(Duration.ofDays(89)));
        getAs(session, "/api/auth/me").andExpect(status().isOk());

        loggedInSince(session, Instant.now().minus(Duration.ofDays(91)));
        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from spring_session where session_id = ?", Integer.class, sessionId(session)))
                .isZero();
    }

    @Test
    void sessaoAbertaAntesDestaRegraContaDesdeQueFoiCriada() throws Exception {
        MockHttpSession session = newUserSession();
        jdbc.update("delete from spring_session_attributes where attribute_name = 'loginAt' "
                + "and session_primary_id = (select primary_id from spring_session where session_id = ?)", sessionId(session));
        getAs(session, "/api/auth/me").andExpect(status().isOk());

        jdbc.update("update spring_session set creation_time = ? where session_id = ?",
                Instant.now().minus(Duration.ofDays(91)).toEpochMilli(), sessionId(session));
        getAs(session, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void sairDeTodosOsAparelhosEncerraTodasAsSessoes() throws Exception {
        String email = "u-" + java.util.UUID.randomUUID() + "@exemplo.com";
        MockHttpSession phone = sessionFrom(mvc.perform(post("/api/auth/register").with(csrf())
                .contentType("application/json").content("{\"name\":\"T\",\"email\":\"" + email + "\",\"password\":\"senhaSegura1\"}"))
                .andReturn());
        MockHttpSession computer = sessionFrom(mvc.perform(post("/api/auth/login").with(csrf())
                .contentType("application/json").content("{\"email\":\"" + email + "\",\"password\":\"senhaSegura1\"}"))
                .andReturn());
        MockHttpSession stranger = newUserSession();

        postAs(computer, "/api/auth/logout-all", null).andExpect(status().isNoContent());

        getAs(phone, "/api/auth/me").andExpect(status().isUnauthorized());
        getAs(computer, "/api/auth/me").andExpect(status().isUnauthorized());
        getAs(stranger, "/api/auth/me").andExpect(status().isOk());
    }
}
