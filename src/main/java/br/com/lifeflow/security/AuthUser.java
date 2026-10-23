package br.com.lifeflow.security;

import java.util.Collection;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** Usuário autenticado. O id vem sempre da sessão, nunca do frontend. */
public class AuthUser extends User {

    private final UUID id;

    public AuthUser(UUID id, String email, String passwordHash, Collection<? extends GrantedAuthority> authorities) {
        super(email, passwordHash, authorities);
        this.id = id;
    }

    public UUID getId() {
        return id;
    }
}
