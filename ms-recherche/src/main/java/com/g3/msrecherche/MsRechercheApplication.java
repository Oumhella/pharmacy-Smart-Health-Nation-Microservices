package com.g3.msrecherche;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MsRechercheApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsRechercheApplication.class, args);
    }
}
