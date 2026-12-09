package com.g4.msmdpclinique.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/** Turns on {@code @Scheduled} (the S3 alert scan and delivery) and exposes the clock they read the time from. */
@Configuration
@EnableScheduling
public class SchedulingConfig {

    @Bean
    @ConditionalOnMissingBean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
