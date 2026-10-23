package br.com.lifeflow.auth;

import br.com.lifeflow.auth.dto.ChangePasswordRequest;
import br.com.lifeflow.auth.dto.LoginRequest;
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
    private final LoginAttemptTracker attempts;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy holderStrategy = SecurityContextHolder.getContextHolderStrategy();

    public AuthController(AuthService authService, AuthenticationManager authenticationManager, UserRepository users,
                          LoginAttemptTracker attempts) {
        this.attempts = attempts;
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
        String key = body.email().trim().toLowerCase() + "|" + request.getRemoteAddr();
        if (attempts.isLocked(key)) {
            throw new TooManyRequestsException("Muitas tentativas de login. Aguarde alguns minutos e tente novamente.", attempts.retryAfterSeconds(key));
        }
        AuthUser principal;
        try {
            principal = startSession(body.email().trim(), body.password(), request, response);
        } catch (AuthenticationException e) {
            attempts.recordFailure(key);
            throw e;
        }
        attempts.recordSuccess(key);
        return UserResponse.from(users.findById(principal.getId()).orElseThrow());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, null);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal AuthUser principal, @Valid @RequestBody ChangePasswordRequest body) {
        authService.changePassword(principal.getId(), body);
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
