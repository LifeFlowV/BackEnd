package br.com.lifeflow.auth.signup;

import br.com.lifeflow.auth.AuthService;
import br.com.lifeflow.auth.OriginLimit;
import br.com.lifeflow.auth.dto.RegisterRequest;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.TooManyRequestsException;
import br.com.lifeflow.mail.EmailSender;
import br.com.lifeflow.security.RequestOrigin;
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
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/**
 * Confirmação do e-mail no cadastro. O pedido de cadastro não cria a conta: envia um link, e a conta nasce quando a
 * pessoa abre o link e digita a senha que escolheu. Assim ninguém abre conta com o e-mail de outra pessoa (quem recebe
 * o link não sabe a senha do intruso; o intruso não recebe o link), e a resposta do cadastro é a mesma para um e-mail
 * novo e para um que já tem conta.
 *
 * <p>Os e-mails saem da mesma conta de envio da recuperação de senha, mas com cota própria, para que um robô fazendo
 * cadastros não deixe ninguém sem recuperar a senha.
 */
@Service
public class SignupConfirmationService {

    private static final Logger log = LoggerFactory.getLogger(SignupConfirmationService.class);
    private static final Duration DAY = Duration.ofHours(24);
    private static final String INVALID_LINK =
            "Este link não vale mais. Se você já confirmou o cadastro, é só entrar; senão, cadastre-se de novo.";

    private final UserRepository users;
    private final PendingSignupRepository pending;
    private final AuthService accounts;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final OriginLimit confirmations;
    private final boolean enabled;
    private final String baseUrl;
    private final Duration tokenTtl;
    private final int maxPerAddressPerHour;
    private final int maxPerAddressPerDay;
    private final int maxPerDay;
    private final String ownerEmail;
    private volatile Instant lastQuotaWarning = Instant.MIN;
    private final SecureRandom random = new SecureRandom();
    /** Envio fora da requisição, para que o tempo de resposta não revele se o e-mail tem conta. */
    private final ExecutorService background;

    public SignupConfirmationService(UserRepository users, PendingSignupRepository pending, AuthService accounts,
                                     PasswordEncoder passwordEncoder, EmailSender emailSender, Clock clock,
                                     PlatformTransactionManager transactionManager,
                                     @Value("${lifeflow.signup.confirm-email:true}") boolean enabled,
                                     @Value("${lifeflow.app.base-url:}") String baseUrl,
                                     @Value("${lifeflow.signup.token-hours:24}") long tokenHours,
                                     @Value("${lifeflow.signup.max-emails-per-address-per-hour:3}") int maxPerAddressPerHour,
                                     @Value("${lifeflow.signup.max-emails-per-address-per-day:5}") int maxPerAddressPerDay,
                                     @Value("${lifeflow.signup.max-emails-per-day:150}") int maxPerDay,
                                     @Value("${lifeflow.signup.max-confirmations-per-client-per-hour:10}") int confirmPerClient,
                                     @Value("${lifeflow.signup.max-confirmations-per-network-per-hour:40}") int confirmPerNetwork,
                                     @Value("${lifeflow.mail.from:}") String ownerEmail,
                                     @Value("${lifeflow.signup.email-async:true}") boolean async) {
        this.users = users;
        this.pending = pending;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.confirmations = OriginLimit.with(clock)
                .perClient(confirmPerClient, Duration.ofHours(1))
                .perNetwork(confirmPerNetwork, Duration.ofHours(1))
                .build();
        this.enabled = enabled;
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.tokenTtl = Duration.ofHours(tokenHours);
        this.maxPerAddressPerHour = maxPerAddressPerHour;
        this.maxPerAddressPerDay = maxPerAddressPerDay;
        this.maxPerDay = maxPerDay;
        this.ownerEmail = ownerEmail.trim();
        this.background = async
                ? new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(100))
                : null;
    }

    /** Sem envio de e-mail configurado não há como confirmar, e o cadastro segue direto (desenvolvimento e testes). */
    public boolean isRequired() {
        return enabled && emailSender.isEnabled() && StringUtils.hasText(baseUrl);
    }

    /** Não informa a quem chama se o e-mail já tem conta nem se o envio deu certo. */
    public void request(RegisterRequest request) {
        if (pending.countByCreatedAtAfter(clock.instant().minus(DAY)) >= maxPerDay) {
            log.warn("Limite diário de e-mails de cadastro atingido ({}).", maxPerDay);
            throw new TooManyRequestsException("Muitos cadastros hoje. Tente novamente amanhã.", Duration.ofHours(1).toSeconds());
        }
        String email = normalize(request.email());
        String name = request.name().trim();
        // A senha é embaralhada em todo pedido, tenha ou não conta, para o tempo de resposta ser o mesmo.
        String passwordHash = passwordEncoder.encode(request.password());
        if (background == null) {
            send(email, name, passwordHash);
            return;
        }
        try {
            background.execute(() -> send(email, name, passwordHash));
        } catch (RejectedExecutionException e) {
            log.warn("Fila de confirmação de cadastro cheia; pedido descartado.");
        }
    }

    /** Cria a conta se o link ainda vale e a senha é a do cadastro. Devolve a conta criada. */
    public User confirm(String token, String password, RequestOrigin origin) {
        long wait = confirmations.tryAcquire(origin);
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas tentativas. Aguarde um pouco e tente novamente.", wait);
        }
        return transaction.execute(status -> {
            Instant now = clock.instant();
            String hash = hash(token);
            PendingSignup signup = pending.findUsable(hash, now)
                    .orElseThrow(() -> new BusinessRuleException(INVALID_LINK));
            if (!passwordEncoder.matches(password, signup.getPasswordHash())) {
                throw new BusinessRuleException("A senha não confere com a escolhida no cadastro. "
                        + "Se não lembrar, cadastre-se de novo.", "password");
            }
            String email = signup.getEmail();
            String name = signup.getName();
            String passwordHash = signup.getPasswordHash();
            if (pending.consume(hash, now) != 1 || users.existsByEmailIgnoreCase(email)) {
                throw new BusinessRuleException(INVALID_LINK);
            }
            pending.invalidateAll(email, now);
            return accounts.createAccount(email, passwordHash, name);
        });
    }

    /** Cadastros não confirmados não ficam guardados depois que o link vence. */
    @EventListener(ApplicationReadyEvent.class)
    void deleteExpired() {
        transaction.executeWithoutResult(status -> pending.deleteOlderThan(clock.instant().minus(tokenTtl)));
    }

    private void send(String email, String name, String passwordHash) {
        try {
            Message message = transaction.execute(status -> issue(email, name, passwordHash));
            if (message == null) return;
            emailSender.send(email, message.subject(), message.text(), message.html());
            warnOwnerIfQuotaIsEnding();
        } catch (RuntimeException e) {
            // Sem o token nem o link no log.
            log.error("Falha ao enviar o e-mail de cadastro: {}", e.getClass().getSimpleName());
        }
    }

    private record Message(String subject, String text, String html) { }

    private Message issue(String email, String name, String passwordHash) {
        Instant now = clock.instant();
        // As linhas contam os envios das últimas 24 horas; antes disso não servem para mais nada.
        pending.deleteOlderThan(now.minus(tokenTtl.compareTo(DAY) > 0 ? tokenTtl : DAY));
        if (pending.countByEmailAndCreatedAtAfter(email, now.minus(Duration.ofHours(1))) >= maxPerAddressPerHour) return null;
        if (pending.countByEmailAndCreatedAtAfter(email, now.minus(DAY)) >= maxPerAddressPerDay) return null;
        if (pending.countByCreatedAtAfter(now.minus(DAY)) >= maxPerDay) return null;

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        if (users.existsByEmailIgnoreCase(email)) {
            pending.save(PendingSignup.noticeOnly(email, hash(token), now));
            return alreadyRegistered();
        }
        pending.save(PendingSignup.waiting(email, name, passwordHash, hash(token), now, now.plus(tokenTtl)));
        return confirmation(baseUrl + "/confirmar-email#token=" + token);
    }

    /** O nome digitado não entra no e-mail: senão daria para mandar qualquer texto para a caixa de outra pessoa. */
    private Message confirmation(String link) {
        String validity = "O link vale por " + tokenTtl.toHours() + " horas e só funciona uma vez.";
        String ignore = "Se você não se cadastrou, ignore este e-mail: nenhuma conta será criada.";
        String href = HtmlUtils.htmlEscape(link);
        return new Message("Confirme seu e-mail no Cronograna",
                "Para terminar o cadastro no Cronograna, abra este link e digite a senha que você escolheu:\n"
                        + link + "\n\n" + validity + "\n\n" + ignore + "\n",
                "<p>Para terminar o cadastro no Cronograna, abra o link abaixo e digite a senha que você escolheu.</p>"
                        + "<p><a href=\"" + href + "\">Confirmar meu e-mail</a></p>"
                        + "<p>" + validity + "</p><p>" + ignore + "</p>");
    }

    private Message alreadyRegistered() {
        String login = baseUrl + "/entrar";
        String forgot = baseUrl + "/esqueci-senha";
        String ignore = "Se não foi você, ignore este e-mail: nada mudou na sua conta.";
        return new Message("Você já tem uma conta no Cronograna",
                "Recebemos um pedido de cadastro com este e-mail, que já tem uma conta no Cronograna.\n\n"
                        + "Para entrar: " + login + "\nSe esqueceu a senha: " + forgot + "\n\n" + ignore + "\n",
                "<p>Recebemos um pedido de cadastro com este e-mail, que já tem uma conta no Cronograna.</p>"
                        + "<p><a href=\"" + HtmlUtils.htmlEscape(login) + "\">Entrar</a> · <a href=\""
                        + HtmlUtils.htmlEscape(forgot) + "\">Esqueci minha senha</a></p><p>" + ignore + "</p>");
    }

    /** Uma vez por dia, quando 80% da cota de e-mails de cadastro foi usada. */
    private void warnOwnerIfQuotaIsEnding() {
        Instant now = clock.instant();
        if (ownerEmail.isEmpty() || lastQuotaWarning.isAfter(now.minus(DAY))) return;
        long sent = pending.countByCreatedAtAfter(now.minus(DAY));
        if (sent * 5 < maxPerDay * 4L) return;
        lastQuotaWarning = now;
        String text = "Cronograna: " + sent + " dos " + maxPerDay + " e-mails de cadastro das últimas 24 horas já foram "
                + "usados. Ao chegar ao limite, novos cadastros são recusados até a cota voltar. "
                + "Se você não esperava esse volume, pode ser abuso.";
        log.warn(text);
        emailSender.send(ownerEmail, "Cronograna: cota de e-mails de cadastro perto do fim", text,
                "<p>" + HtmlUtils.htmlEscape(text) + "</p>");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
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
