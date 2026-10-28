package br.com.lifeflow;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Base dos testes de integração. Usa o PostgreSQL local do perfil "test" (banco lifeflow_test; ver
 * src/test/resources/application-test.yml). Cada teste cria usuários com e-mail único, então não depende de banco limpo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper mapper;

    /** Cadastra um usuário novo e devolve a sessão autenticada. */
    protected MockHttpSession newUserSession() throws Exception {
        String email = "u-" + UUID.randomUUID() + "@exemplo.com";
        MvcResult result = mvc.perform(MockMvcRequestBuilders.post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("name", "Teste", "email", email, "password", "senhaSegura1"))))
                .andReturn();
        return sessionFrom(result);
    }

    protected ResultActions getAs(MockHttpSession s, String url) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(url).session(s).cookie(sessionCookie(s)));
    }

    protected ResultActions postAs(MockHttpSession s, String url, Object body) throws Exception {
        var req = MockMvcRequestBuilders.post(url).session(s).cookie(sessionCookie(s)).with(csrf());
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    protected ResultActions putAs(MockHttpSession s, String url, Object body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put(url).session(s).cookie(sessionCookie(s)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)));
    }

    protected ResultActions deleteAs(MockHttpSession s, String url) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.delete(url).session(s).cookie(sessionCookie(s)).with(csrf()));
    }

    protected MockHttpSession sessionFrom(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie("LIFEFLOW_SESSION");
        if (cookie == null) throw new AssertionError("A resposta não devolveu o cookie de sessão.");
        return new MockHttpSession(null, cookie.getValue());
    }

    protected Cookie sessionCookie(MockHttpSession session) {
        return new Cookie("LIFEFLOW_SESSION", session.getId());
    }

    protected String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected String json(ResultActions result, String path) throws Exception {
        Object value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
        return String.valueOf(value);
    }
}
