package com.g4.macertsoc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * S3 · maCERT-Santé &amp; SOC ({@code ms-macert-soc}, groupe G4).
 * <p>
 * Contrat de référence : {@code doc/g4-ms-macert-soc-integration.md} (v2.2).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class MsMacertSocApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsMacertSocApplication.class, args);
    }
}
