package br.com.lifeflow.security;

import org.springframework.boot.web.server.Cookie;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * O cookie de sessão, montado a partir de {@code server.servlet.session.cookie}. Desde o Spring Boot 4 o cookie
 * automático muda conforme o servidor é embutido ou não (nos testes com MockMvc ele sairia com outro nome e sem
 * prazo); declarado aqui, os testes conferem o mesmo cookie que vai para o ar.
 */
@Configuration
class SessionCookieConfig {

    @Bean
    DefaultCookieSerializer sessionCookieSerializer(ServerProperties server) {
        Cookie cookie = server.getServlet().getSession().getCookie();
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName(cookie.getName());
        serializer.setUseHttpOnlyCookie(cookie.getHttpOnly());
        serializer.setUseSecureCookie(cookie.getSecure());
        serializer.setCookieMaxAge((int) cookie.getMaxAge().toSeconds());
        serializer.setSameSite(cookie.getSameSite().attributeValue());
        return serializer;
    }
}
