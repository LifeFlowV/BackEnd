package br.com.lifeflow.mail;

import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Envia pela API HTTP do Brevo. Usa HTTPS porque o plano gratuito do Render bloqueia as portas SMTP (25, 465 e 587).
 */
class BrevoEmailSender implements EmailSender {

    private final RestClient client;
    private final String from;
    private final String fromName;

    BrevoEmailSender(RestClient.Builder builder, String apiKey, String from, String fromName) {
        this.client = builder.baseUrl("https://api.brevo.com/v3").defaultHeader("api-key", apiKey).build();
        this.from = from;
        this.fromName = fromName;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        client.post().uri("/smtp/email")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "sender", Map.of("email", from, "name", fromName),
                        "to", List.of(Map.of("email", to)),
                        "subject", subject,
                        "textContent", text,
                        "htmlContent", html))
                .retrieve()
                .toBodilessEntity();
    }
}
