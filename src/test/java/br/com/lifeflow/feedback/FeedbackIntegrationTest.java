package br.com.lifeflow.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class FeedbackIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private List<Map<String, Object>> savedFor(MockHttpSession s) throws Exception {
        UUID userId = UUID.fromString(json(getAs(s, "/api/auth/me"), "$.id"));
        return jdbc.queryForList("select message, page from feedback where user_id = ? order by created_at", userId);
    }

    @Test
    void gravaAOpiniaoDaPessoaComATela() throws Exception {
        MockHttpSession s = newUserSession();

        postAs(s, "/api/feedback", Map.of("message", "  Não achei o botão de pagar.  ", "page", "/financas/cartoes"))
                .andExpect(status().isNoContent());
        postAs(s, "/api/feedback", Map.of("message", "Gostei.")).andExpect(status().isNoContent());

        assertThat(savedFor(s)).extracting(row -> row.get("message"), row -> row.get("page")).containsExactly(
                org.assertj.core.api.Assertions.tuple("Não achei o botão de pagar.", "/financas/cartoes"),
                org.assertj.core.api.Assertions.tuple("Gostei.", null));
        // entra na cópia dos dados da pessoa (LGPD)
        getAs(s, "/api/user-data/export").andExpect(jsonPath("$.data.feedback.length()").value(2));
    }

    @Test
    void recusaTextoVazioOuGrandeDemais() throws Exception {
        MockHttpSession s = newUserSession();

        postAs(s, "/api/feedback", Map.of("message", "   ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.message").exists());
        postAs(s, "/api/feedback", Map.of("message", "a".repeat(2001))).andExpect(status().isBadRequest());

        assertThat(savedFor(s)).isEmpty();
    }

    @Test
    void exigeLogin() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/feedback").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"oi\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void limitaMensagensSeguidas() throws Exception {
        MockHttpSession s = newUserSession();
        for (int i = 0; i < 20; i++) postAs(s, "/api/feedback", Map.of("message", "oi")).andExpect(status().isNoContent());

        postAs(s, "/api/feedback", Map.of("message", "oi")).andExpect(status().isTooManyRequests());
    }
}
