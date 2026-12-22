package br.com.lifeflow.mail;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** Escolhe o envio de e-mail por MAIL_PROVIDER: "brevo", "log" (desenvolvimento) ou "none" (padrão). */
@Configuration
class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    EmailSender emailSender(Environment environment,
                            @Value("${lifeflow.mail.provider:none}") String provider,
                            @Value("${lifeflow.mail.from:}") String from,
                            @Value("${lifeflow.mail.from-name:Tempo e Troco}") String fromName,
                            @Value("${lifeflow.mail.brevo-api-key:}") String brevoApiKey) {
        return switch (provider.trim().toLowerCase(Locale.ROOT)) {
            case "brevo" -> brevo(brevoApiKey.trim(), from.trim(), fromName);
            case "log" -> {
                if (environment.acceptsProfiles(Profiles.of("prod"))) {
                    log.error("MAIL_PROVIDER=log não é permitido em produção (gravaria links de senha no log). Envio desativado.");
                    yield new DisabledEmailSender();
                }
                yield new LogEmailSender();
            }
            case "none", "" -> new DisabledEmailSender();
            default -> {
                log.error("MAIL_PROVIDER desconhecido: {}. Envio de e-mail desativado.", provider);
                yield new DisabledEmailSender();
            }
        };
    }

    private static EmailSender brevo(String apiKey, String from, String fromName) {
        List<String> missing = new ArrayList<>();
        if (!StringUtils.hasText(apiKey)) missing.add("BREVO_API_KEY");
        if (!StringUtils.hasText(from)) missing.add("MAIL_FROM");
        if (!missing.isEmpty()) {
            log.error("Envio de e-mail desativado. Falta configurar: {}.", String.join(", ", missing));
            return new DisabledEmailSender();
        }
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return new BrevoEmailSender(RestClient.builder().requestFactory(factory), apiKey, from, fromName);
    }
}
