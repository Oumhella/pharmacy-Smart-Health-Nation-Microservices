package com.g4.macertsoc.integration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.g4.macertsoc.config.MacertProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Client OAuth2 {@code client_credentials} de {@code ms-macert-soc} auprès de G1 ({@code POST {IDENTITY}/oauth2/token}, §10.1, T6).
 * <p>
 * Le jeton obtenu est mis en cache par scope et réutilisé jusqu'à <b>30 secondes avant son expiration</b>.
 * Aucun secret ni jeton n'est jamais écrit dans les journaux (§16).
 */
@Service
public class ClientJetonSysteme {

    private static final Logger log = LoggerFactory.getLogger(ClientJetonSysteme.class);
    static final Duration MARGE_EXPIRATION = Duration.ofSeconds(30);
    private static final long TTL_PAR_DEFAUT_S = 300L;
    private static final String CLE_SANS_SCOPE = "";

    private final RestClient restClient;
    private final MacertProperties proprietes;
    private final Clock horloge;
    private final Map<String, JetonEnCache> cache = new ConcurrentHashMap<>();
    private final ReentrantLock verrou = new ReentrantLock();

    @Autowired
    public ClientJetonSysteme(RestClient.Builder builder, MacertProperties proprietes, Clock horloge) {
        this(ClientsHttp.construire(builder, Duration.ofSeconds(2), Duration.ofSeconds(3)), proprietes, horloge);
    }

    ClientJetonSysteme(RestClient restClient, MacertProperties proprietes, Clock horloge) {
        this.restClient = restClient;
        this.proprietes = proprietes;
        this.horloge = horloge;
    }

    /** Retourne un jeton système valide (sans scope spécifique), en le réutilisant jusqu'à 30 s avant expiration. */
    public String obtenirJeton() {
        return obtenirJeton(null);
    }

    /**
     * Retourne un jeton système valide pour le scope demandé (ex. {@code comptes.lecture} pour les comptes G1, D23),
     * réutilisé jusqu'à 30 secondes avant son expiration (§10.1).
     */
    public String obtenirJeton(String scope) {
        String cle = normaliserScope(scope);
        JetonEnCache existant = cache.get(cle);
        if (estEncoreValide(existant)) {
            return existant.valeur();
        }

        verrou.lock();
        try {
            JetonEnCache revu = cache.get(cle);
            if (estEncoreValide(revu)) {
                return revu.valeur();
            }
            JetonEnCache nouveau = demanderJeton(cle);
            cache.put(cle, nouveau);
            return nouveau.valeur();
        } finally {
            verrou.unlock();
        }
    }

    /** Vide le cache (par exemple après un 401 renvoyé par un service appelé). */
    public void invaliderCache() {
        cache.clear();
    }

    private boolean estEncoreValide(JetonEnCache jeton) {
        if (jeton == null) {
            return false;
        }
        return horloge.instant().isBefore(jeton.expireLe().minus(MARGE_EXPIRATION));
    }

    private JetonEnCache demanderJeton(String scope) {
        String clientId = proprietes.client().id();
        String clientSecret = proprietes.client().secret();
        if (!StringUtils.hasText(clientSecret)) {
            throw new JetonSystemeIndisponibleException(
                    "Le secret OAuth2 de S3 (MACERT_CLIENT_SECRET) n'est pas configuré.");
        }

        String basic = Base64.getEncoder()
                .encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));

        MultiValueMap<String, String> formulaire = new LinkedMultiValueMap<>();
        formulaire.add("grant_type", "client_credentials");
        if (StringUtils.hasText(scope)) {
            formulaire.add("scope", scope);
        }

        String url = proprietes.services().identityBaseUrl().replaceAll("/+$", "") + "/oauth2/token";
        Instant debut = horloge.instant();

        ReponseJeton reponse;
        try {
            reponse = restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(formulaire)
                    .retrieve()
                    .body(ReponseJeton.class);
        } catch (HttpStatusCodeException e) {
            log.warn("Échec d'obtention du jeton système auprès de G1 : HTTP {}", e.getStatusCode().value());
            throw new JetonSystemeIndisponibleException(
                    "G1 a refusé la demande de jeton système (HTTP " + e.getStatusCode().value() + ").", e);
        } catch (RestClientException e) {
            log.warn("G1 injoignable pour l'obtention du jeton système ({}).", e.getClass().getSimpleName());
            throw new JetonSystemeIndisponibleException("G1 indisponible lors de l'obtention du jeton système.", e);
        }

        if (reponse == null || !StringUtils.hasText(reponse.accessToken())) {
            throw new JetonSystemeIndisponibleException("Réponse vide ou sans access_token de G1.");
        }

        long ttl = reponse.expiresIn() > 0 ? reponse.expiresIn() : TTL_PAR_DEFAUT_S;
        return new JetonEnCache(reponse.accessToken(), debut.plusSeconds(ttl));
    }

    private static String normaliserScope(String scope) {
        return StringUtils.hasText(scope) ? scope.trim() : CLE_SANS_SCOPE;
    }

    record JetonEnCache(String valeur, Instant expireLe) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReponseJeton(String accessToken, String tokenType, long expiresIn, String scope) {
    }
}
