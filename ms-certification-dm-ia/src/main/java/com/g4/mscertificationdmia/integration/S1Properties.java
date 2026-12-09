package com.g4.mscertificationdmia.integration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "s2.s1")
public record S1Properties(
        String baseUrl,
        @DefaultValue("3000") int timeoutMs,
        @DefaultValue("1") int retries) {
}
