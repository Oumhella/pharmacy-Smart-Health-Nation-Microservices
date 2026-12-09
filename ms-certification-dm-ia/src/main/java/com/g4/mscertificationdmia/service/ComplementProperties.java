package com.g4.mscertificationdmia.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "s2.complement")
public record ComplementProperties(
        @DefaultValue("15") int deadlineDays,
        @DefaultValue("3") int maxRounds) {
}
