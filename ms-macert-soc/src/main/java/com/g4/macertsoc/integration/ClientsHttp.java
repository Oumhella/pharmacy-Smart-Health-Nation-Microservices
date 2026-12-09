package com.g4.macertsoc.integration;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Fabrique commune de {@link RestClient} HTTP/1.1 avec délais maîtrisés (§10, §17.2).
 * Utilise {@link SimpleClientHttpRequestFactory} (HTTP/1.1 sans mise à niveau {@code h2c} ni ouverture
 * anticipée de sélecteur réseau au démarrage du contexte).
 */
public final class ClientsHttp {

    private ClientsHttp() {
    }

    public static RestClient construire(RestClient.Builder builder, Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory fabrique = new SimpleClientHttpRequestFactory();
        fabrique.setConnectTimeout(connectTimeout);
        fabrique.setReadTimeout(readTimeout);
        return builder.clone().requestFactory(fabrique).build();
    }
}
