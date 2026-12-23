package br.com.lifeflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.CookieSerializer.CookieValue;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reenvia o cookie de sessão a cada pedido de quem está logado, para o prazo no navegador contar do último uso,
 * como no servidor. Sem isto o cookie venceria 7 dias depois do login, mesmo com o app em uso.
 * Vem antes do restante da cadeia: se o pedido for "sair", o cabeçalho que apaga o cookie é escrito depois e vale.
 */
class SessionCookieRenewalFilter extends OncePerRequestFilter {

    private final CookieSerializer cookies;

    SessionCookieRenewalFilter(CookieSerializer cookies) {
        this.cookies = cookies;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && request.getUserPrincipal() != null) {
            cookies.writeCookieValue(new CookieValue(request, response, session.getId()));
        }
        chain.doFilter(request, response);
    }
}
