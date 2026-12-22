package br.com.lifeflow.mail;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class BrevoEmailSenderTest {

    @Test
    void enviaNoFormatoDaApiDoBrevo() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BrevoEmailSender sender = new BrevoEmailSender(builder, "chave-de-teste", "nao-responda@exemplo.com", "LifeFlow");
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "chave-de-teste"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.sender.email").value("nao-responda@exemplo.com"))
                .andExpect(jsonPath("$.to[0].email").value("maria@exemplo.com"))
                .andExpect(jsonPath("$.subject").value("Assunto"))
                .andExpect(jsonPath("$.textContent").value("texto"))
                .andExpect(jsonPath("$.htmlContent").value("<p>html</p>"))
                .andRespond(withStatus(HttpStatus.CREATED));

        sender.send("maria@exemplo.com", "Assunto", "texto", "<p>html</p>");

        server.verify();
    }
}
