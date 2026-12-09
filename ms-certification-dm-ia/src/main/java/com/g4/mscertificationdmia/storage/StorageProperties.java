package com.g4.mscertificationdmia.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "s2.storage")
public record StorageProperties(
        String endpoint,
        String accessKey,
        String secretKey,
        @DefaultValue("s2-dossier-documents") String documentsBucket,
        @DefaultValue("s2-sealed-test-sets") String testSetsBucket) {
}
