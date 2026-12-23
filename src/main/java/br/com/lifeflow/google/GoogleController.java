package br.com.lifeflow.google;

import br.com.lifeflow.security.AuthUser;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/google")
public class GoogleController {

    private static final String STATE = "google_oauth_state";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GoogleService service;

    public GoogleController(GoogleService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public GoogleService.Status status(@AuthenticationPrincipal AuthUser user) {
        return service.status(user.getId());
    }

    /** Devolve o endereço do Google onde a pessoa autoriza o acesso. */
    @PostMapping("/connect")
    public Map<String, String> connect(HttpSession session) {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String url = service.authorizationUrl(state);
        session.setAttribute(STATE, state);
        return Map.of("url", url);
    }

    /** Volta do Google. O "state" prova que foi esta mesma sessão que pediu a conexão. */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@AuthenticationPrincipal AuthUser user, HttpSession session,
                                         @RequestParam(required = false) String code, @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String error) {
        String expected = (String) session.getAttribute(STATE);
        session.removeAttribute(STATE);
        String outcome;
        if (expected == null || state == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
            outcome = "erro";
        } else if (error != null || code == null) {
            outcome = "cancelado";
        } else {
            outcome = service.connect(user.getId(), code);
        }
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(service.settingsUrl(outcome))).build();
    }

    @PostMapping("/sync")
    public GoogleSync.Result sync(@AuthenticationPrincipal AuthUser user) {
        return service.sync(user.getId());
    }

    @DeleteMapping("/connection")
    public ResponseEntity<Void> disconnect(@AuthenticationPrincipal AuthUser user) {
        service.disconnect(user.getId());
        return ResponseEntity.noContent().build();
    }
}
