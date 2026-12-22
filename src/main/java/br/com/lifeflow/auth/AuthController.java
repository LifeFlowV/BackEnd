package br.com.lifeflow.auth;

import br.com.lifeflow.auth.dto.ChangePasswordRequest;
import br.com.lifeflow.auth.dto.LoginRequest;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.security.SessionRevoker;
import java.time.Clock;
import java.time.Duration;
import br.com.lifeflow.common.exception.TooManyRequestsException;
import org.springframework.security.core.AuthenticationException;
import br.com.lifeflow.auth.dto.RegisterRequest;
import br.com.lifeflow.auth.dto.UserResponse;
import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository users;
    private final LoginThrottle throttle;
    private final SessionRevoker sessions;
    private final LoginAttemptTracker passwordChecks;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy holderStrategy = SecurityContextHolder.getContextHolderStrategy();

    public AuthController(AuthService authService, AuthenticationManager authenticationManager, UserRepository users,
                          LoginThrottle throttle, SessionRevoker sessions, Clock clock) {
        this.throttle = throttle;
        this.sessions = sessions;
        this.passwordChecks = new LoginAttemptTracker(5, Duration.ofMinutes(15), clock);
        this.authService = authService;
        this.authenticationManager = authenticationManager;
        this.users = users;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest body,
                                                 HttpServletRequest request, HttpServletResponse response) {
        var user = authService.register(body);
        startSession(user.getEmail(), body.password(), request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(user));
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest body,
                              HttpServletRequest request, HttpServletResponse response) {
        String origin = request.getRemoteAddr();
        long wait = throttle.retryAfterSeconds(body.email(), origin);
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas tentativas de login. Aguarde alguns minutos e tente novamente.", wait);
        }
        AuthUser principal;
        try {
            principal = startSession(body.email().trim(), body.password(), request, response);
        } catch (AuthenticationException e) {
            throttle.recordFailure(body.email(), origin);
            throw e;
        }
        throttle.recordSuccess(body.email(), origin);
        return UserResponse.from(users.findById(principal.getId()).orElseThrow());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, null);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal AuthUser principal, @Valid @RequestBody ChangePasswordRequest body,
                                               HttpServletRequest request) {
        // Quem pegar uma sessão aberta não pode adivinhar a senha atual sem limite.
        String key = principal.getId().toString();
        long wait = passwordChecks.isLocked(key) ? passwordChecks.retryAfterSeconds(key) : 0;
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas tentativas. Aguarde alguns minutos e tente novamente.", wait);
        }
        try {
            authService.changePassword(principal.getId(), body);
        } catch (BusinessRuleException e) {
            if ("currentPassword".equals(e.getField())) passwordChecks.recordFailure(key);
            throw e;
        }
        passwordChecks.recordSuccess(key);
        sessions.revokeOthers(principal.getUsername(), request.getSession().getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthUser principal) {
        return UserResponse.from(users.findById(principal.getId()).orElseThrow());
    }

    private AuthUser startSession(String email, String password, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(email, password));
        if (request.getSession(false) != null) {
            request.changeSessionId(); // evita fixação de sessão
        }
        SecurityContext context = holderStrategy.createEmptyContext();
        context.setAuthentication(authentication);
        holderStrategy.setContext(context);
        contextRepository.saveContext(context, request, response);
        return (AuthUser) authentication.getPrincipal();
    }
}
