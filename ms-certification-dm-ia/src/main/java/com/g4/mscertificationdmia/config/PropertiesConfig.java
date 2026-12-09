package com.g4.mscertificationdmia.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({S2Properties.Recertification.class, S2Properties.Evaluation.class, S2Properties.S3.class})
class PropertiesConfig {
}
