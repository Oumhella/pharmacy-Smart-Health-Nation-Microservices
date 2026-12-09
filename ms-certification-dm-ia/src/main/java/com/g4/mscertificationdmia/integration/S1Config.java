package com.g4.mscertificationdmia.integration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(S1Properties.class)
class S1Config {

    @Bean
    RestClient s1RestClient(S1Properties props) {
        Duration timeout = Duration.ofMillis(props.timeoutMs());
        HttpClient http = HttpClient.newBuilder().connectTimeout(timeout).build();   // redirects: never
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().baseUrl(props.baseUrl()).requestFactory(factory).build();
    }
}
