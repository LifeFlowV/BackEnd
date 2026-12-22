package br.com.lifeflow.google;

import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.event.EventRepository;
import br.com.lifeflow.google.GoogleLink.Origin;
import br.com.lifeflow.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Conexão com o Google Agenda. Só existe quando GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET e APP_BASE_URL estão
 * preenchidos; sem eles o app se comporta como antes.
 */
@Service
public class GoogleService {

    private static final Logger log = LoggerFactory.getLogger(GoogleService.class);

    public record Status(boolean available, boolean connected, String email, Instant lastSyncAt, boolean needsReconnect, String error) { }

    private final GoogleClient client;
    private final TokenCipher cipher;
    private final String baseUrl;
    private final GoogleConnectionRepository connections;
    private final GoogleLinkRepository links;
    private final EventRepository events;
    private final UserRepository users;
    private final GoogleSync sync;
    private final Clock clock;
    private final TransactionTemplate tx;
    /** Uma sincronização por pessoa de cada vez (o servidor é uma instância só). */
    private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

    GoogleService(@Value("${lifeflow.google.client-id:}") String clientId,
                  @Value("${lifeflow.google.client-secret:}") String clientSecret,
                  @Value("${lifeflow.app.base-url:}") String baseUrl,
                  @Value("${lifeflow.google.authorize-url}") String authorizeUrl,
                  @Value("${lifeflow.google.token-url}") String tokenUrl,
                  @Value("${lifeflow.google.revoke-url}") String revokeUrl,
                  @Value("${lifeflow.google.api-url}") String apiUrl,
                  GoogleConnectionRepository connections, GoogleLinkRepository links, EventRepository events, UserRepository users,
                  GoogleSync sync, Clock clock, ObjectMapper mapper, PlatformTransactionManager transactions) {
        boolean configured = StringUtils.hasText(clientId) && StringUtils.hasText(clientSecret) && StringUtils.hasText(baseUrl);
        this.client = configured ? new GoogleClient(clientId.trim(), clientSecret.trim(),
                new GoogleClient.Endpoints(authorizeUrl, tokenUrl, revokeUrl, apiUrl), mapper) : null;
        this.cipher = configured ? new TokenCipher(clientSecret.trim()) : null;
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.connections = connections;
        this.links = links;
        this.events = events;
        this.users = users;
        this.sync = sync;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    public Status status(UUID userId) {
        if (client == null) return new Status(false, false, null, null, false, null);
        return connections.findByUserId(userId).filter(GoogleConnection::isConnected)
                .map(c -> new Status(true, true, c.getAccountEmail(), c.getLastSyncAt(), c.isNeedsReconnect(), c.getLastError()))
                .orElseGet(() -> new Status(true, false, null, null, false, null));
    }

    String redirectUri() {
        return baseUrl + "/api/google/callback";
    }

    String settingsUrl(String outcome) {
        return baseUrl + "/configuracoes?google=" + outcome;
    }

    String authorizationUrl(String state) {
        requireAvailable();
        return client.authorizationUrl(redirectUri(), state);
    }

    /** Troca o código do Google pelo acesso. Devolve o resultado para a tela: conectado, sem-permissao ou erro. */
    String connect(UUID userId, String code) {
        requireAvailable();
        ReentrantLock lock = lock(userId);
        lock.lock();
        try {
            GoogleClient.Tokens tokens = client.exchange(code, redirectUri());
            // A tela do Google deixa a pessoa desmarcar a agenda.
            if (tokens.refreshToken() == null || !tokens.scope().contains(GoogleClient.SCOPE)) return "sem-permissao";
            String email = client.accountEmail(tokens.accessToken());
            tx.executeWithoutResult(status -> save(userId, email, cipher.encrypt(tokens.refreshToken())));
            return "conectado";
        } catch (GoogleException e) {
            log.warn("Falha ao conectar ao Google: {} {}", e.status(), e.reason());
            return "erro";
        } finally {
            lock.unlock();
        }
    }

    private void save(UUID userId, String email, String token) {
        GoogleConnection c = connections.findByUserId(userId).orElseGet(() -> new GoogleConnection(userId));
        if (c.getAccountEmail() != null && !c.getAccountEmail().equalsIgnoreCase(String.valueOf(email))) {
            // Outra conta: o que veio da anterior fica só no app; o que é do app vai para a nova.
            links.findByUserId(userId).forEach(link -> {
                if (link.getOrigin() == Origin.APP) links.delete(link);
                else link.ignore();
            });
        } else if (c.getId() != null && !c.isConnected()) {
            // Apagado aqui enquanto estava desconectado não apaga no Google.
            links.findByUserId(userId).forEach(link -> {
                if (events.findByIdAndUserId(link.getEventId(), userId).isEmpty()) link.ignore();
            });
        }
        c.connect(email, token);
        connections.save(c);
    }

    GoogleSync.Result sync(UUID userId) {
        requireAvailable();
        ReentrantLock lock = lock(userId);
        // Outra aba já está sincronizando: não há o que fazer aqui.
        if (!lock.tryLock()) return new GoogleSync.Result(0, 0, 0, 0, 0, false);
        try {
            GoogleConnection c = connections.findByUserId(userId).filter(GoogleConnection::isConnected)
                    .orElseThrow(() -> new BusinessRuleException("Conecte sua conta do Google primeiro."));
            try {
                String accessToken = client.refresh(cipher.decrypt(c.getRefreshToken())).accessToken();
                ZoneId zone = zoneOf(userId);
                GoogleSync.Result result = sync.run(userId, client, accessToken, zone, LocalDate.now(clock.withZone(zone)));
                if (!result.pending()) update(userId, connection -> connection.synced(Instant.now(clock)));
                return result;
            } catch (GoogleException e) {
                log.warn("Falha na sincronização com o Google: {} {}", e.status(), e.reason());
                update(userId, connection -> connection.failed(e.userMessage(), e.accessLost()));
                throw new BusinessRuleException(e.userMessage());
            } catch (IllegalStateException e) {
                log.error("Não foi possível sincronizar com o Google", e);
                String message = "Não foi possível usar o acesso gravado. Conecte o Google de novo.";
                update(userId, connection -> connection.failed(message, true));
                throw new BusinessRuleException(message);
            }
        } finally {
            lock.unlock();
        }
    }

    public void disconnect(UUID userId) {
        ReentrantLock lock = lock(userId);
        lock.lock();
        try {
            revoke(token(userId));
            update(userId, GoogleConnection::disconnect);
        } finally {
            lock.unlock();
        }
    }

    /** Token gravado, para retirar o acesso depois que a conta for excluída. Nulo quando não há. */
    public String token(UUID userId) {
        if (cipher == null) return null;
        try {
            return connections.findByUserId(userId).filter(GoogleConnection::isConnected)
                    .map(c -> cipher.decrypt(c.getRefreshToken())).orElse(null);
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /** Avisa o Google de que o acesso não será mais usado. Se não der, o token some do banco do mesmo jeito. */
    public void revoke(String token) {
        if (client == null || token == null) return;
        try {
            client.revoke(token);
        } catch (GoogleException e) {
            log.warn("Não foi possível retirar o acesso no Google: {} {}", e.status(), e.reason());
        }
    }

    private void update(UUID userId, java.util.function.Consumer<GoogleConnection> change) {
        tx.executeWithoutResult(status -> connections.findByUserId(userId).ifPresent(change));
    }

    private ZoneId zoneOf(UUID userId) {
        try {
            return users.findById(userId).map(u -> ZoneId.of(u.getTimezone())).orElse(clock.getZone());
        } catch (DateTimeException e) {
            return clock.getZone();
        }
    }

    private ReentrantLock lock(UUID userId) {
        return locks.computeIfAbsent(userId, id -> new ReentrantLock());
    }

    private void requireAvailable() {
        if (client == null) throw new BusinessRuleException("A integração com o Google Agenda não está configurada no servidor.");
    }
}
