package br.com.lifeflow.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Envio "aos pedaços" (chunked) não diz o tamanho: o limite precisa valer na leitura. */
class RequestSizeLimitFilterTest {

    private static MockHttpServletRequest unknownLength(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login") {
            @Override public int getContentLength() { return -1; }
            @Override public long getContentLengthLong() { return -1; }
        };
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void envioSemTamanhoDeclaradoTambemTemLimite() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new RequestSizeLimitFilter().doFilter(unknownLength("x".repeat(100_000)), response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void envioSemTamanhoDeclaradoDentroDoLimiteChegaInteiro() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        new RequestSizeLimitFilter().doFilter(unknownLength("{\"a\":1}"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(new String(chain.getRequest().getInputStream().readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("{\"a\":1}");
    }
}
