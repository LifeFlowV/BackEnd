package br.com.lifeflow.google;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Conta do Google ligada a uma pessoa. Sem token = desconectada (o endereço fica para reconhecer a mesma conta). */
@Entity
@Table(name = "google_connection")
public class GoogleConnection extends UserOwnedEntity {

    @Column(name = "account_email", length = 320) private String accountEmail;
    @Column(name = "refresh_token", length = 2048) private String refreshToken;
    @Column(name = "last_sync_at") private Instant lastSyncAt;
    @Column(name = "last_error", length = 300) private String lastError;
    @Column(name = "needs_reconnect", nullable = false) private boolean needsReconnect;

    protected GoogleConnection() { }

    public GoogleConnection(UUID userId) { super(userId); }

    public void connect(String email, String encryptedToken) {
        this.accountEmail = email;
        this.refreshToken = encryptedToken;
        this.lastError = null;
        this.needsReconnect = false;
        this.lastSyncAt = null;
    }

    public void disconnect() {
        this.refreshToken = null;
        this.lastError = null;
        this.needsReconnect = false;
        this.lastSyncAt = null;
    }

    public void synced(Instant when) {
        this.lastSyncAt = when;
        this.lastError = null;
    }

    public void failed(String message, boolean reconnect) {
        this.lastError = message;
        this.needsReconnect = reconnect;
    }

    public boolean isConnected() { return refreshToken != null; }
    public String getAccountEmail() { return accountEmail; }
    public String getRefreshToken() { return refreshToken; }
    public Instant getLastSyncAt() { return lastSyncAt; }
    public String getLastError() { return lastError; }
    public boolean isNeedsReconnect() { return needsReconnect; }
}
