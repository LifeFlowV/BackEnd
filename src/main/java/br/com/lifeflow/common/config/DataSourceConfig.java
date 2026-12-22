package br.com.lifeflow.common.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/** Builds JDBC settings from local DB_* values or Supabase/Vercel PostgreSQL URLs without exposing credentials. */
@Configuration
public class DataSourceConfig {

    @Bean
    HikariDataSource dataSource(Environment environment,
            @Value("${DB_URL:${spring.datasource.url:}}") String explicitJdbcUrl,
            @Value("${DB_USER:${spring.datasource.username:lifeflow}}") String configuredUser,
            @Value("${DB_PASSWORD:${spring.datasource.password:lifeflow_dev}}") String configuredPassword) {
        HikariConfig config = new HikariConfig();
        String pooledUrl = firstNonBlank(environment.getProperty("POSTGRES_PRISMA_URL"),
                environment.getProperty("POSTGRES_URL"));

        if (StringUtils.hasText(explicitJdbcUrl)) {
            config.setJdbcUrl(explicitJdbcUrl);
            config.setUsername(configuredUser);
            config.setPassword(configuredPassword);
        } else if (StringUtils.hasText(pooledUrl)) {
            applyPostgresUri(config, pooledUrl);
        } else {
            config.setJdbcUrl("jdbc:postgresql://localhost:5432/lifeflow");
            config.setUsername(configuredUser);
            config.setPassword(configuredPassword);
        }
        config.setPoolName("lifeflow-db");
        config.setMaximumPoolSize(Integer.parseInt(environment.getProperty("DB_POOL_SIZE", "3")));
        config.setMinimumIdle(0);
        config.setConnectionTimeout(30_000);
        config.setValidationTimeout(5_000);
        // -1 só no treino do Dockerfile, que sobe o servidor sem banco. O padrão (1) falha se o banco não responder.
        config.setInitializationFailTimeout(Long.parseLong(environment.getProperty("DB_INIT_FAIL_TIMEOUT", "1")));
        config.addDataSourceProperty("prepareThreshold", "0");
        return new HikariDataSource(config);
    }

    private static void applyPostgresUri(HikariConfig config, String connectionString) {
        URI uri = URI.create(connectionString);
        String scheme = uri.getScheme();
        if (!"postgres".equals(scheme) && !"postgresql".equals(scheme)) {
            throw new IllegalArgumentException("A URL de conexão PostgreSQL deve usar postgres:// ou postgresql://.");
        }
        String jdbcUrl = "jdbc:postgresql://" + uri.getHost()
                + (uri.getPort() > 0 ? ":" + uri.getPort() : "")
                + (StringUtils.hasText(uri.getRawPath()) ? uri.getRawPath() : "/postgres");
        List<String> parameters = new ArrayList<>();
        if (StringUtils.hasText(uri.getRawQuery())) {
            for (String parameter : uri.getRawQuery().split("&")) {
                String name = parameter.split("=", 2)[0];
                if (!name.equalsIgnoreCase("pgbouncer") && !name.equalsIgnoreCase("connection_limit")) {
                    parameters.add(parameter.replace("connect_timeout=", "connectTimeout="));
                }
            }
        }
        if (parameters.stream().noneMatch(p -> p.startsWith("prepareThreshold="))) {
            parameters.add("prepareThreshold=0");
        }
        if (parameters.stream().noneMatch(p -> p.startsWith("sslmode="))) {
            parameters.add("sslmode=require");
        }
        config.setJdbcUrl(jdbcUrl + "?" + String.join("&", parameters));

        String userInfo = uri.getRawUserInfo();
        if (StringUtils.hasText(userInfo)) {
            String[] credentials = userInfo.split(":", 2);
            config.setUsername(decodeUriComponent(credentials[0]));
            if (credentials.length == 2) {
                config.setPassword(decodeUriComponent(credentials[1]));
            }
        }
    }

    private static String decodeUriComponent(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static String firstNonBlank(String first, String second) {
        return StringUtils.hasText(first) ? first : second;
    }
}
