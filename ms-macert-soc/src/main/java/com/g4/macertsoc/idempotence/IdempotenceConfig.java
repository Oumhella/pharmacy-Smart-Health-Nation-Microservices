package com.g4.macertsoc.idempotence;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/** Configuration de l'idempotence et de la purge planifiée (T4). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class IdempotenceConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock horlogeUtc() {
        return Clock.systemUTC();
    }
}

