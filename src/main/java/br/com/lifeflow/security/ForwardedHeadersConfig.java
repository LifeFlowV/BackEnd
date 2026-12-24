package br.com.lifeflow.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;

/**
 * Substitui o filtro de proxy padrão do Spring para ignorar o cabeçalho {@code Forwarded}. Vercel, Cloudflare e Render
 * informam o endereço pelos cabeçalhos {@code X-Forwarded-*}; o Spring daria preferência ao {@code Forwarded}, que
 * então seria escolhido por quem chama. (A partir do Spring Boot 4.2 há uma propriedade para isto.)
 */
@Configuration
@ConditionalOnProperty(value = "server.forward-headers-strategy", havingValue = "framework")
public class ForwardedHeadersConfig {

    @Bean
    FilterRegistrationBean<ForwardedHeaderFilter> forwardedHeaderFilter() {
        FilterRegistrationBean<ForwardedHeaderFilter> registration = new FilterRegistrationBean<>(new XForwardedOnly());
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    private static class XForwardedOnly extends ForwardedHeaderFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            super.doFilterInternal(new WithoutForwarded(request), response, chain);
        }
    }

    private static class WithoutForwarded extends HttpServletRequestWrapper {
        WithoutForwarded(HttpServletRequest request) {
            super(request);
        }

        private static boolean hidden(String name) {
            return "Forwarded".equalsIgnoreCase(name);
        }

        @Override
        public String getHeader(String name) {
            return hidden(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return hidden(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !hidden(name)).toList());
        }
    }
}
