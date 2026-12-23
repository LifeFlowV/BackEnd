package br.com.lifeflow.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.core.serializer.support.SerializingConverter;

/**
 * Como o Spring Session grava e lê o conteúdo da sessão. As sessões duram dias e atravessam publicações: se uma
 * atualização mudar o formato do que foi gravado, a pessoa só precisa entrar de novo, em vez de receber erro até o
 * cookie vencer.
 */
@Configuration
class SessionReadingConfig {

    private static final Logger log = LoggerFactory.getLogger(SessionReadingConfig.class);

    /** O nome do bean é o que o Spring Session procura. */
    @Bean
    ConversionService springSessionConversionService() {
        DeserializingConverter reader = new DeserializingConverter();
        GenericConversionService service = new GenericConversionService();
        service.addConverter(Object.class, byte[].class, new SerializingConverter());
        service.addConverter(byte[].class, Object.class, bytes -> {
            try {
                return reader.convert(bytes);
            } catch (RuntimeException e) {
                log.warn("Sessão gravada ilegível; será pedido login de novo ({}).", e.getClass().getSimpleName());
                return null;
            }
        });
        return service;
    }
}
