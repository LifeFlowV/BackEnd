package br.com.lifeflow.auth;

import br.com.lifeflow.user.User;
import br.com.lifeflow.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Cookie que marca um aparelho em que a pessoa já entrou. Não dá acesso a nada: só faz o limite de senha errada ser
 * contado para o aparelho, e não para a conta. É assinado com o hash da senha, então não precisa de tabela nem de
 * segredo novo, e deixa de valer quando a senha muda.
 */
@Component
public class KnownDevice {

    static final String COOKIE = "LIFEFLOW_DEVICE";
    private static final Duration TTL = Duration.ofDays(180);
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final UserRepository users;
    private final Clock clock;
    private final boolean secure;
    private final SecureRandom random = new SecureRandom();

    public KnownDevice(UserRepository users, Clock clock, @Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        this.users = users;
        this.clock = clock;
        this.secure = secure;
    }

    /** Identificador do aparelho se o cookie vale para este e-mail; vazio caso contrário. */
    public Optional<String> recognize(HttpServletRequest request, String email) {
        var cookie = WebUtils.getCookie(request, COOKIE);
        if (cookie == null || cookie.getValue().length() > 200) return Optional.empty();
        return users.findByEmailIgnoreCase(email.trim()).flatMap(user -> verify(user, cookie.getValue()));
    }

    /** Grava o cookie se o aparelho ainda não tem um válido para esta conta. */
    public void remember(User user, HttpServletRequest request, HttpServletResponse response) {
        var cookie = WebUtils.getCookie(request, COOKIE);
        if (cookie != null && cookie.getValue().length() <= 200 && verify(user, cookie.getValue()).isPresent()) return;
        issue(user, response);
    }

    /** Grava um cookie novo (depois de entrar ou de trocar a senha). */
    public void issue(User user, HttpServletResponse response) {
        byte[] bytes = new byte[18];
        random.nextBytes(bytes);
        String device = ENCODER.encodeToString(bytes);
        long issued = clock.instant().getEpochSecond();
        String value = "v1." + issued + "." + device + "." + sign(user, issued, device);
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, value)
                .path("/api/auth").httpOnly(true).secure(secure).sameSite("Lax").maxAge(TTL).build().toString());
    }

    private Optional<String> verify(User user, String value) {
        String[] parts = value.split("\\.");
        if (parts.length != 4 || !"v1".equals(parts[0])) return Optional.empty();
        long issued;
        try {
            issued = Long.parseLong(parts[1]);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        if (Instant.ofEpochSecond(issued).plus(TTL).isBefore(clock.instant())) return Optional.empty();
        boolean valid = MessageDigest.isEqual(sign(user, issued, parts[2]).getBytes(StandardCharsets.UTF_8),
                parts[3].getBytes(StandardCharsets.UTF_8));
        return valid ? Optional.of(parts[2]) : Optional.empty();
    }

    private static String sign(User user, long issued, String device) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(user.getPasswordHash().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return ENCODER.encodeToString(mac.doFinal(("device|" + user.getId() + "|" + issued + "|" + device)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
