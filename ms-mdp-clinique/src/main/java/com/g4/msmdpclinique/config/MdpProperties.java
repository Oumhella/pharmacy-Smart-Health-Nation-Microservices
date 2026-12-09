package com.g4.msmdpclinique.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mdp")
public record MdpProperties(Kafka kafka, Minio minio, Seed seed) {

    public record Kafka(Topics topics) {
        /** {@code inboundC}: G2's dispensation topic; its dead-letter topic is {@code <inboundC>.dlq}. */
        public record Topics(String outboundA, String inboundB, String inboundC) {
        }
    }

    public record Minio(String endpoint, String accessKey, String secretKey, String bucket) {
    }

    public record Seed(boolean enabled) {
    }
}
