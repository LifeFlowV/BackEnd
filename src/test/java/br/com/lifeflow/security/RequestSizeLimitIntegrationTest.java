package br.com.lifeflow.security;

import br.com.lifeflow.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RequestSizeLimitIntegrationTest extends AbstractIntegrationTest {

    @Test
    void envioEnormeSemLoginERecusadoAntesDeSerLido() throws Exception {
        String body = "{\"email\":\"a@b.com\",\"password\":\"" + "x".repeat(100_000) + "\"}";

        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void envioEnormeDeQuemEntrouTambemERecusado() throws Exception {
        MockHttpSession session = newUserSession();

        postAs(session, "/api/feedback", Map.of("message", "oi", "sobra", "x".repeat(100_000)))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    void extratoComOMaximoDeLinhasContinuaPassando() throws Exception {
        MockHttpSession session = newUserSession();
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        String account = idOf(postAs(session, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING",
                "openingBalance", 0, "openingDate", today.minusDays(30).toString())));
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            lines.add(Map.of("ref", "2026" + "0".repeat(60) + i, "date", today.toString(), "amount", -1,
                    "description", "Pagamento com cartão de débito ".repeat(8) + i));
        }

        postAs(session, "/api/imports/preview", Map.of("accountId", account, "lines", lines)).andExpect(status().isOk());
    }
}
