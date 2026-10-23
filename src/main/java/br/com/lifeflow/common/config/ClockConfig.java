package br.com.lifeflow.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Relógio único da aplicação, no fuso configurado (ADR-006). Facilita testes e evita "hoje" inconsistente. */
@Configuration
public class ClockConfig {
    @Bean
    Clock clock(@Value("${lifeflow.zone:America/Sao_Paulo}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
