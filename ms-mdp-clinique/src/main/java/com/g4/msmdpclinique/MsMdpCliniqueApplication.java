package com.g4.msmdpclinique;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan("com.g4.msmdpclinique.config")
public class MsMdpCliniqueApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsMdpCliniqueApplication.class, args);
    }
}
