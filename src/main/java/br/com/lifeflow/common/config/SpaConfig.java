package br.com.lifeflow.common.config;

import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serve o frontend compilado (classpath:/static) e devolve index.html para rotas do React (ex.: /financas/contas).
 * Rotas /api/** nunca caem aqui. Sem frontend empacotado (desenvolvimento), nada é servido.
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**").addResourceLocations("classpath:/static/").resourceChain(true).addResolver(new PathResourceResolver() {
            @Override
            protected Resource getResource(String resourcePath, Resource location) throws IOException {
                if (resourcePath.startsWith("api/")) return null;
                Resource requested = location.createRelative(resourcePath);
                if (requested.exists() && requested.isReadable()) return requested;
                Resource index = new ClassPathResource("/static/index.html");
                return index.exists() ? index : null;
            }
        });
    }
}
