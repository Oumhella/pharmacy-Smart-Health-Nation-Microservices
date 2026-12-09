package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.config.MacertProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The one HTTP client used towards the gateway: the token endpoint and S3's event gate, both with timeouts. */
@Configuration
public class MacertHttpConfig {

    public static final String REST_CLIENT = "macertRestClient";

    @Bean(REST_CLIENT)
    public RestClient macertRestClient(MacertProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.connectTimeout().toMillis());
        factory.setReadTimeout((int) properties.readTimeout().toMillis());
        return RestClient.builder().requestFactory(factory).build();
    }
}
