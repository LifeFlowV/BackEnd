package br.com.lifeflow.auth;

import br.com.lifeflow.auth.dto.ChangePasswordRequest;
import br.com.lifeflow.auth.dto.ConfirmSignupRequest;
import br.com.lifeflow.auth.signup.SignupConfirmationService;
import br.com.lifeflow.auth.dto.LoginRequest;
import br.com.lifeflow.security.SessionRevoker;
import br.com.lifeflow.common.exception.TooManyRequestsException;
import org.springframework.security.core.AuthenticationException;
import br.com.lifeflow.auth.dto.RegisterRequest;
import br.com.lifeflow.auth.dto.UserResponse;
import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.security.RequestOrigin;
import br.com.lifeflow.security.SessionMaxAge;
import br.com.lifeflow.user.User;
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
    private final PasswordConfirmation confirmation;
    private final SignupLimit signups;
    private final KnownDevice devices;
    private final SignupConfirmationService emailConfirmation;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy holderStrategy = SecurityContextHolder.getContextHolderStrategy();

    public AuthController(AuthService authService, AuthenticationManager authenticationManager, UserRepository users,
                          LoginThrottle throttle, SessionRevoker sessions, PasswordConfirmation confirmation,
                          SignupLimit signups, KnownDevice devices, SignupConfirmationService emailConfirmation) {
        this.emailConfirmation = emailConfirmation;
        this.signups = signups;
        this.devices = devices;
        this.throttle = throttle;
        this.sessions = sessions;
        this.confirmation = confirmation;
        this.authService = authService;
        this.authenticationManager = authenticationManager;
        this.users = users;
    }

    /**
     * Com envio de e-mail configurado, responde 202 (exista ou não a conta) e a conta só nasce em
     * {@link #confirmRegistration}. Sem ele, cria a conta na hora e responde 201.
     */
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest body,
                                                 HttpServletRequest request, HttpServletResponse response) {
        long wait = signups.tryAcquire(RequestOrigin.of(request));
        if (wait > 0) {
            throw new TooManyRequestsException("Muitos cadastros seguidos a partir daqui. Aguarde um pouco e tente novamente.", wait);
        }
        if (emailConfirmation.isRequired()) {
            emailConfirmation.request(body);
            return ResponseEntity.accepted().build();
        }
        var user = authService.register(body);
        return signIn(user, body.password(), request, response);
    }

    @PostMapping("/register/confirm")
    public ResponseEntity<UserResponse> confirmRegistration(@Valid @RequestBody ConfirmSignupRequest body,
                                                            HttpServletRequest request, HttpServletResponse response) {
        var user = emailConfirmation.confirm(body.token(), body.password(), RequestOrigin.of(request));
        return signIn(user, body.password(), request, response);
    }

    private ResponseEntity<UserResponse> signIn(User user, String password, HttpServletRequest request,
                                                HttpServletResponse response) {
        startSession(user.getEmail(), password, request, response);
        devices.issue(user, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(user));
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest body,
                              HttpServletRequest request, HttpServletResponse response) {
        RequestOrigin origin = RequestOrigin.of(request);
        String device = devices.recognize(request, body.email()).orElse(null);
        long wait = throttle.retryAfterSeconds(body.email(), origin, device);
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas tentativas de login. Aguarde alguns minutos e tente novamente.", wait);
        }
        AuthUser principal;
        try {
            principal = startSession(body.email().trim(), body.password(), request, response);
        } catch (AuthenticationException e) {
            throttle.recordFailure(body.email(), origin, device);
            throw e;
        }
        throttle.recordSuccess(body.email(), origin, device);
        var user = users.findById(principal.getId()).orElseThrow();
        devices.remember(user, request, response);
        return UserResponse.from(user);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, null);
        return ResponseEntity.noContent().build();
    }

    /** Encerra o login em todos os aparelhos, inclusive neste. */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutEverywhere(@AuthenticationPrincipal AuthUser principal, HttpServletRequest request,
                                                 HttpServletResponse response) {
        sessions.revokeAll(principal.getUsername());
        new SecurityContextLogoutHandler().logout(request, response, null);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal AuthUser principal, @Valid @RequestBody ChangePasswordRequest body,
                                               HttpServletRequest request, HttpServletResponse response) {
        confirmation.guard(principal.getId().toString(), "currentPassword", () -> {
            authService.changePassword(principal.getId(), body);
            return null;
        });
        sessions.revokeOthers(principal.getUsername(), request.getSession().getId());
        devices.issue(users.findById(principal.getId()).orElseThrow(), response);   // a senha nova muda a assinatura
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthUser principal, HttpServletRequest request,
                           HttpServletResponse response) {
        var user = users.findById(principal.getId()).orElseThrow();
        devices.remember(user, request, response);   // quem já estava logado antes disto também fica marcado
        return UserResponse.from(user);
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
        request.getSession().setAttribute(SessionMaxAge.LOGIN_AT, System.currentTimeMillis());
        return (AuthUser) authentication.getPrincipal();
    }
}
