package br.com.lifeflow.auth.reset;

import br.com.lifeflow.auth.LoginThrottle;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.mail.EmailSender;
import br.com.lifeflow.security.SessionRevoker;
import br.com.lifeflow.user.User;
import br.com.lifeflow.user.UserRepository;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/** "Esqueci minha senha": gera um link de uso único, envia por e-mail e troca a senha. */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Duration HISTORY = Duration.ofHours(24);

    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final SessionRevoker sessions;
    private final LoginThrottle throttle;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final String baseUrl;
    private final Duration tokenTtl;
    private final int maxPerUserPerHour;
    private final int maxPerDay;
    private final int maxPerUserPerDay;
    /** Remetente dos e-mails, que é a caixa de quem cuida do app: recebe o aviso de cota perto do fim. */
    private final String ownerEmail;
    private volatile Instant lastQuotaWarning = Instant.MIN;
    private final SecureRandom random = new SecureRandom();
    /** Envio fora da requisição, para que o tempo de resposta não revele se o e-mail tem conta. */
    private final ExecutorService background;

    public PasswordResetService(UserRepository users, PasswordResetTokenRepository tokens, PasswordEncoder passwordEncoder,
                                EmailSender emailSender, SessionRevoker sessions, LoginThrottle throttle, Clock clock,
                                PlatformTransactionManager transactionManager,
                                @Value("${lifeflow.app.base-url:}") String baseUrl,
                                @Value("${lifeflow.password-reset.token-minutes:30}") long tokenMinutes,
                                @Value("${lifeflow.password-reset.max-per-user-per-hour:3}") int maxPerUserPerHour,
                                @Value("${lifeflow.password-reset.max-per-user-per-day:5}") int maxPerUserPerDay,
                                @Value("${lifeflow.password-reset.max-per-day:100}") int maxPerDay,
                                @Value("${lifeflow.mail.from:}") String ownerEmail,
                                @Value("${lifeflow.password-reset.async:true}") boolean async) {
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.sessions = sessions;
        this.throttle = throttle;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.tokenTtl = Duration.ofMinutes(tokenMinutes);
        this.maxPerUserPerHour = maxPerUserPerHour;
        this.maxPerDay = maxPerDay;
        this.maxPerUserPerDay = maxPerUserPerDay;
        this.ownerEmail = ownerEmail.trim();
        this.background = async
                ? new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(100))
                : null;
    }

    /** O link precisa de um endereço fixo do site; ele nunca vem da requisição (evita link para domínio falso). */
    public boolean isAvailable() {
        return emailSender.isEnabled() && StringUtils.hasText(baseUrl);
    }

    /** Não informa a quem chama se o e-mail existe nem se o envio deu certo. */
    public void request(String email) {
        String normalized = email.trim();
        if (background == null) {
            sendLink(normalized);
            return;
        }
        try {
            background.execute(() -> sendLink(normalized));
        } catch (RejectedExecutionException e) {
            log.warn("Fila de recuperação de senha cheia; pedido descartado.");
        }
    }

    private void sendLink(String email) {
        try {
            Issued issued = transaction.execute(status -> issue(email));
            if (issued == null) return;
            String link = baseUrl + "/redefinir-senha#token=" + issued.token();
            emailSender.send(issued.email(), "Redefinir sua senha do Cronograna", textBody(link), htmlBody(link));
            warnOwnerIfQuotaIsEnding();
        } catch (RuntimeException e) {
            // Sem o token nem o link no log.
            log.error("Falha ao enviar o e-mail de recuperação de senha: {}", e.getClass().getSimpleName());
        }
    }

    /** Uma vez por dia, quando 80% da cota de e-mails foi usada. */
    private void warnOwnerIfQuotaIsEnding() {
        Instant now = clock.instant();
        if (ownerEmail.isEmpty() || lastQuotaWarning.isAfter(now.minus(HISTORY))) return;
        long sent = tokens.countByCreatedAtAfter(now.minus(HISTORY));
        if (sent * 5 < maxPerDay * 4L) return;
        lastQuotaWarning = now;
        String text = "Cronograna: " + sent + " dos " + maxPerDay + " e-mails de recuperação de senha das últimas 24 horas "
                + "já foram usados. Ao chegar ao limite, ninguém mais recebe o link até a cota voltar. "
                + "Se você não esperava esse volume, pode ser abuso.";
        log.warn(text);
        emailSender.send(ownerEmail, "Cronograna: cota de e-mails perto do fim", text, "<p>" + HtmlUtils.htmlEscape(text) + "</p>");
    }

    private record Issued(String email, String token) { }

    private Issued issue(String email) {
        Instant now = clock.instant();
        tokens.deleteOlderThan(now.minus(HISTORY));
        User user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) return null;
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1))) >= maxPerUserPerHour) return null;
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(HISTORY)) >= maxPerUserPerDay) return null;
        if (tokens.countByCreatedAtAfter(now.minus(HISTORY)) >= maxPerDay) {
            log.warn("Limite diário de e-mails de recuperação atingido ({}).", maxPerDay);
            return null;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new PasswordResetToken(user.getId(), hash(token), now, now.plus(tokenTtl)));
        return new Issued(user.getEmail(), token);
    }

    /** Troca a senha, invalida os demais links, encerra as sessões e libera o login. Devolve o e-mail da conta. */
    public String reset(String token, String newPassword) {
        String email = transaction.execute(status -> {
            Instant now = clock.instant();
            String hash = hash(token);
            if (tokens.consume(hash, now) != 1) {
                throw new BusinessRuleException("Este link é inválido ou expirou. Peça um novo.");
            }
            UUID userId = tokens.findByTokenHash(hash).orElseThrow().getUserId();
            User user = users.findById(userId).orElseThrow();
            user.changePasswordHash(passwordEncoder.encode(newPassword));
            users.saveAndFlush(user);
            tokens.invalidateAll(userId, now);
            return user.getEmail();
        });
        sessions.revokeAll(email);
        throttle.clearAccount(email);
        return email;
    }

    private String textBody(String link) {
        return "Recebemos um pedido para redefinir a senha da sua conta no Cronograna.\n\n"
                + "Para escolher uma nova senha, abra este link (vale por " + tokenTtl.toMinutes() + " minutos e só funciona uma vez):\n"
                + link + "\n\n"
                + "Se você não fez esse pedido, ignore este e-mail. Sua senha continua a mesma.\n";
    }

    private String htmlBody(String link) {
        String href = HtmlUtils.htmlEscape(link);
        return "<p>Recebemos um pedido para redefinir a senha da sua conta no Cronograna.</p>"
                + "<p><a href=\"" + href + "\">Escolher uma nova senha</a></p>"
                + "<p>O link vale por " + tokenTtl.toMinutes() + " minutos e só funciona uma vez.</p>"
                + "<p>Se você não fez esse pedido, ignore este e-mail. Sua senha continua a mesma.</p>";
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        if (background == null) return;
        background.shutdown();
        background.awaitTermination(5, TimeUnit.SECONDS);
    }
}
