package com.g4.macertsoc.integration.http;

import com.g4.macertsoc.config.MacertProperties;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.integration.ClientCertificationS2;
import com.g4.macertsoc.integration.ClientJetonSysteme;
import com.g4.macertsoc.integration.ClientsHttp;
import com.g4.macertsoc.integration.JetonSystemeIndisponibleException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/**
 * Client REST de S2 ({@code ms-certification-dm-ia}, flux M2, §10.2).
 */
@Component
@ConditionalOnProperty(name = "macert.stubs-enabled", havingValue = "false", matchIfMissing = true)
public class ClientHttpCertificationS2 implements ClientCertificationS2 {

    private final RestClient restClient;
    private final MacertProperties proprietes;
    private final ClientJetonSysteme jetons;

    @Autowired
    public ClientHttpCertificationS2(RestClient.Builder builder, MacertProperties proprietes, ClientJetonSysteme jetons) {
        this(ClientsHttp.construire(builder, Duration.ofSeconds(2), Duration.ofSeconds(2)), proprietes, jetons);
    }

    protected ClientHttpCertificationS2(RestClient restClient, MacertProperties proprietes, ClientJetonSysteme jetons) {
        this.restClient = restClient;
        this.proprietes = proprietes;
        this.jetons = jetons;
    }

    @Override
    public AccuseM2 envoyerIncident(DemandeM2 demande) {
        String base = proprietes.services().s2BaseUrl().replaceAll("/+$", "");
        String url = base + "/api/v1/certification/incidents";

        try {
            return executerEnvoi(url, demande, obtenirJeton());
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode().value() == 401) {
                jetons.invaliderCache();
                try {
                    return executerEnvoi(url, demande, obtenirJeton());
                } catch (RestClientException retryEx) {
                    throw new ApiException(CodeErreur.S2_INDISPONIBLE, "S2 a refusé le jeton système.");
                }
            }
            throw new ApiException(CodeErreur.S2_INDISPONIBLE,
                    "S2 a répondu HTTP " + e.getStatusCode().value() + ".");
        } catch (RestClientException e) {
            throw new ApiException(CodeErreur.S2_INDISPONIBLE, "S2 injoignable lors de l'envoi M2.");
        }
    }

    private AccuseM2 executerEnvoi(String url, DemandeM2 demande, String jeton) {
        AccuseM2 accuse = restClient.post()
                .uri(url)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton)
                .header("Idempotency-Key", demande.incidentId())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(demande)
                .retrieve()
                .body(AccuseM2.class);
        if (accuse == null || !StringUtils.hasText(accuse.referenceS2())) {
            throw new ApiException(CodeErreur.S2_INDISPONIBLE, "Réponse S2 invalide (reference_s2 manquante).");
        }
        return accuse;
    }

    private String obtenirJeton() {
        try {
            return jetons.obtenirJeton();
        } catch (JetonSystemeIndisponibleException e) {
            throw new ApiException(CodeErreur.S2_INDISPONIBLE, e.getMessage());
        }
    }
}
