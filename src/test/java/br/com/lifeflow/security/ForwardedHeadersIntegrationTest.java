package br.com.lifeflow.security;

import br.com.lifeflow.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Os cabeçalhos de proxy como em produção ({@code forward-headers-strategy: framework}). */
@TestPropertySource(properties = {
        "server.forward-headers-strategy=framework",
        "lifeflow.signup.max-per-client-per-hour=2"
})
class ForwardedHeadersIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ApplicationContext context;

    private int register(String forwardedFor, String forwarded) throws Exception {
        var body = Map.of("name", "Teste", "email", "u-" + UUID.randomUUID() + "@exemplo.com", "password", "senhaSegura1");
        return mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body))
                        .header("X-Forwarded-For", forwardedFor)
                        .header("Forwarded", forwarded))
                .andReturn().getResponse().getStatus();
    }

    /** Nenhum proxy do caminho escreve o cabeçalho Forwarded: quem o manda é quem chamou, e ele não pode valer. */
    @Test
    void oCabecalhoForwardedNaoTrocaOEnderecoInformadoPeloProxy() throws Exception {
        assertThat(register("203.0.113.7", "for=198.51.100.1")).isEqualTo(201);
        assertThat(register("203.0.113.7", "for=198.51.100.2")).isEqualTo(201);

        assertThat(register("203.0.113.7", "for=198.51.100.3")).isEqualTo(429);
    }

    @Test
    void soExisteUmFiltroDeProxy() {
        assertThat(context.getBeansOfType(FilterRegistrationBean.class).values())
                .filteredOn(registration -> registration.getFilter() instanceof ForwardedHeaderFilter)
                .hasSize(1);
    }

    /** Serve para conferir no ar, sem acesso aos registros, se o provedor entrega o endereço de quem conectou. */
    @Test
    void aSaudeDoServidorDizSeOEnderecoDaRedeChegou() throws Exception {
        mvc.perform(get("/api/actuator/health").header("CF-Connecting-IP", "203.0.113.9"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rede-Informada", "sim"));
        mvc.perform(get("/api/actuator/health"))
                .andExpect(header().string("X-Rede-Informada", "nao"));
    }
}
