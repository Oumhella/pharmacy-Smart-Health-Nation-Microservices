package com.g4.macertsoc.correlation;

import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestInterceptor;

/**
 * Propage automatiquement {@code X-Correlation-ID} sur les appels REST sortants effectués
 * via {@code RestClient.Builder} (G1, S1, S2 M2, S4 M4 — §8.2, T4).
 */
@Configuration(proxyBeanMethods = false)
public class PropagateurCorrelation {

    @Bean
    RestClientCustomizer propagateurCorrelationRestClient() {
        ClientHttpRequestInterceptor intercepteur = (requete, corps, execution) -> {
            if (!requete.getHeaders().containsKey(FiltreCorrelation.EN_TETE)) {
                FiltreCorrelation.idCourant()
                        .ifPresent(id -> requete.getHeaders().add(FiltreCorrelation.EN_TETE, id));
            }
            return execution.execute(requete, corps);
        };
        return builder -> builder.requestInterceptor(intercepteur);
    }
}

