package br.com.lifeflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Prazo máximo do login: além de vencer depois de dias sem uso, ele acaba um tempo fixo depois de a pessoa entrar, para
 * que um aparelho perdido ou uma sessão copiada não valham para sempre.
 */
public class SessionMaxAge extends OncePerRequestFilter {

    /** Quando a pessoa entrou, em milissegundos. */
    public static final String LOGIN_AT = "loginAt";

    private final Duration maxAge;
    private final Clock clock;

    SessionMaxAge(Duration maxAge, Clock clock) {
        this.maxAge = maxAge;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && request.getUserPrincipal() != null) {
            // Sessões abertas antes desta regra não têm o atributo: contam desde que foram criadas.
            long since = session.getAttribute(LOGIN_AT) instanceof Long at ? at : session.getCreationTime();
            if (Instant.ofEpochMilli(since).plus(maxAge).isBefore(clock.instant())) {
                session.invalidate();
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
