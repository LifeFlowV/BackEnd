package br.com.lifeflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Na resposta da saúde do servidor, diz se o CF-Connecting-IP chegou (sem mostrar o endereço). É o que os limites por
 * rede usam (ver {@link RequestOrigin}); assim dá para conferir no ar se o provedor continua entregando.
 */
@Component
public class EdgeAddressMarker extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().equals(request.getContextPath() + "/api/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String edge = request.getHeader("CF-Connecting-IP");
        response.setHeader("X-Rede-Informada", edge == null || edge.isBlank() ? "nao" : "sim");
        chain.doFilter(request, response);
    }
}
