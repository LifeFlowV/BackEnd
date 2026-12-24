package br.com.lifeflow.auth.signup;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pending_signup")
public class PendingSignup {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 254)
    private String email;

    @Column(updatable = false, length = 120)
    private String name;

    @Column(name = "password_hash", updatable = false, length = 100)
    private String passwordHash;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected PendingSignup() { }

    private PendingSignup(String email, String name, String passwordHash, String tokenHash, Instant createdAt,
                          Instant expiresAt, Instant usedAt) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.name = name;
        this.passwordHash = passwordHash;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.usedAt = usedAt;
    }

    static PendingSignup waiting(String email, String name, String passwordHash, String tokenHash, Instant now, Instant expiresAt) {
        return new PendingSignup(email, name, passwordHash, tokenHash, now, expiresAt, null);
    }

    /** Só registra que um aviso foi enviado a quem já tem conta; não pode ser confirmado. */
    static PendingSignup noticeOnly(String email, String tokenHash, Instant now) {
        return new PendingSignup(email, null, null, tokenHash, now, now, now);
    }

    String getEmail() { return email; }
    String getName() { return name; }
    String getPasswordHash() { return passwordHash; }
}
