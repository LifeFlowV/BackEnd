package br.com.lifeflow.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

/** Usa o PostgreSQL local do perfil "test" (o Flyway roda de verdade). */
class AuthIntegrationTest extends AbstractIntegrationTest {

    private static String registerJson(String email, String password) {
        return "{\"name\":\"Maria\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String uniqueEmail() {
        return "u-" + UUID.randomUUID() + "@exemplo.com";
    }

    @Test
    void cadastroIniciaSessaoEMeRetornaOUsuario() throws Exception {
        String email = uniqueEmail();
        MvcResult result = mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(registerJson(email, "senhaSegura1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        MockHttpSession session = sessionFrom(result);
        mvc.perform(get("/api/auth/me").session(session).cookie(sessionCookie(session)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void emailDuplicadoIgnorandoMaiusculasRetorna409() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/register").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(registerJson(email, "senhaSegura1")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(registerJson(email.toUpperCase(), "senhaSegura1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void dadosInvalidosRetornam400ComErroPorCampo() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(registerJson("nao-e-email", "curta")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void semSessaoOEndpointProtegidoRetorna401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void semTokenCsrfOPostEhRecusado() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(registerJson(uniqueEmail(), "senhaSegura1")))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginComSenhaErradaRetorna401ELoginCorretoRetorna200() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/register").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(registerJson(email, "senhaSegura1")))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"errada123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("E-mail ou senha inválidos."));

        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"senhaSegura1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void apos5FalhasOLoginEBloqueadoMesmoComASenhaCorreta() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(registerJson(email, "senhaSegura1")))
                .andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"errada123\"}")).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"senhaSegura1\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("Retry-After"));
    }

    @Test
    void senhaFracaSemNumeroOuSemLetraERecusada() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(registerJson(uniqueEmail(), "somenteletras")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.password").exists());
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(registerJson(uniqueEmail(), "12345678")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void trocaDeSenhaExigeASenhaAtualEPassaAValerNoProximoLogin() throws Exception {
        String email = uniqueEmail();
        MvcResult reg = mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(registerJson(email, "senhaSegura1")))
                .andExpect(status().isCreated()).andReturn();
        org.springframework.mock.web.MockHttpSession session = sessionFrom(reg);

        mvc.perform(post("/api/auth/password").session(session).cookie(sessionCookie(session)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"errada123\",\"newPassword\":\"novaSenha2\"}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.currentPassword").exists());
        mvc.perform(post("/api/auth/password").session(session).cookie(sessionCookie(session)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"senhaSegura1\",\"newPassword\":\"novaSenha2\"}")).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"senhaSegura1\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"novaSenha2\"}")).andExpect(status().isOk());
    }

    @Test
    void respostasDaApiTrazemCabecalhosDeSeguranca() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Frame-Options", "DENY"));
    }

    private String register(String email) throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, "senhaSegura1"))).andExpect(status().isCreated());
        return email;
    }

    private org.springframework.test.web.servlet.ResultActions loginFrom(String origin, String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf()).with(request -> {
                    request.setRemoteAddr(origin);
                    return request;
                }).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void trocarDeOrigemNaoContornaOBloqueioDaConta() throws Exception {
        String email = register(uniqueEmail());
        for (int i = 0; i < 20; i++) {
            loginFrom("10.0.0." + i, email, "errada123").andExpect(status().isUnauthorized());
        }
        loginFrom("10.0.1.1", email, "senhaSegura1").andExpect(status().isTooManyRequests());
    }

    @Test
    void trocarASenhaEncerraAsOutrasSessoesEMantemAAtual() throws Exception {
        String email = register(uniqueEmail());
        MockHttpSession current = sessionFrom(loginFrom("10.1.0.1", email, "senhaSegura1").andReturn());
        MockHttpSession other = sessionFrom(loginFrom("10.1.0.2", email, "senhaSegura1").andReturn());
        getAs(other, "/api/auth/me").andExpect(status().isOk());

        postAs(current, "/api/auth/password", java.util.Map.of("currentPassword", "senhaSegura1", "newPassword", "novaSenha2"))
                .andExpect(status().isNoContent());

        getAs(current, "/api/auth/me").andExpect(status().isOk());
        getAs(other, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void adivinharASenhaAtualTemLimite() throws Exception {
        MockHttpSession session = newUserSession();
        java.util.Map<String, String> wrong = java.util.Map.of("currentPassword", "errada123", "newPassword", "novaSenha2");
        for (int i = 0; i < 5; i++) postAs(session, "/api/auth/password", wrong).andExpect(status().isUnprocessableContent());
        postAs(session, "/api/auth/password", java.util.Map.of("currentPassword", "senhaSegura1", "newPassword", "novaSenha2"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void emailLongoCadastraEAbreSessao() throws Exception {
        String email = "a".repeat(60) + "@" + "b".repeat(60) + "." + UUID.randomUUID() + ".com";
        register(email);
        MockHttpSession session = sessionFrom(loginFrom("10.2.0.1", email, "senhaSegura1").andExpect(status().isOk()).andReturn());
        getAs(session, "/api/auth/me").andExpect(status().isOk());
    }

    @Test
    void semProvedorDeEmailARecuperacaoAvisaQueNaoEstaAtivada() throws Exception {
        mvc.perform(post("/api/auth/password/forgot").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alguem@exemplo.com\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void senhaEnormeNoLoginRespondeComoSenhaErradaENaoComErroInterno() throws Exception {
        String email = register(uniqueEmail());
        loginFrom("10.3.0.1", email, "á1".repeat(60)).andExpect(status().isUnauthorized());
    }
}
