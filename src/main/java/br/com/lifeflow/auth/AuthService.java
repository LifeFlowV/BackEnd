package br.com.lifeflow.auth;

import br.com.lifeflow.auth.dto.ChangePasswordRequest;
import br.com.lifeflow.auth.dto.RegisterRequest;
import br.com.lifeflow.auth.reset.PasswordResetTokenRepository;
import java.time.Clock;
import br.com.lifeflow.common.exception.BusinessRuleException;
import java.util.UUID;
import br.com.lifeflow.category.CategoryService;
import br.com.lifeflow.paymentmethod.PaymentMethodService;
import br.com.lifeflow.user.User;
import br.com.lifeflow.user.UserRepository;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final CategoryService categoryService;
    private final PaymentMethodService paymentMethodService;
    private final PasswordResetTokenRepository resetTokens;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, CategoryService categoryService,
                       PaymentMethodService paymentMethodService, PasswordResetTokenRepository resetTokens, Clock clock) {
        this.resetTokens = resetTokens;
        this.clock = clock;
        this.paymentMethodService = paymentMethodService;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.categoryService = categoryService;
    }

    @Transactional
    public User register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyUsedException();
        }
        return createAccount(email, passwordEncoder.encode(request.password()), request.name().trim());
    }

    /** Grava a conta e o que toda conta nova recebe. Quem chama já normalizou o e-mail e embaralhou a senha. */
    @Transactional
    public User createAccount(String email, String passwordHash, String name) {
        User user = new User(email, passwordHash, name);
        User saved = users.saveAndFlush(user);
        categoryService.restoreDefaults(saved.getId());
        paymentMethodService.ensureDefaults(saved.getId());
        return saved;
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest req) {
        User user = users.findById(userId).orElseThrow();
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("A senha atual está incorreta.", "currentPassword");
        }
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("A nova senha deve ser diferente da atual.", "newPassword");
        }
        user.changePasswordHash(passwordEncoder.encode(req.newPassword()));
        users.saveAndFlush(user);
        resetTokens.invalidateAll(userId, clock.instant());
    }
}
