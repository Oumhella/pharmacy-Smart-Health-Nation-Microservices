package com.g4.mscertificationdmia.outbox;

import com.g4.mscertificationdmia.api.CorrelationIdFilter;
import com.g4.mscertificationdmia.config.S2Properties;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Delivers one decision to S3 (POST /api/v1/macert/incidents/{incident}/decisions-s2) with S2's own
 * client_credentials token ({@code sub = ms-certification-dm-ia}). Classifies the outcome for the dispatcher:
 * delivered, retry later (429, 5xx, timeout, network, token endpoint down, 401 after token renewal) or permanent
 * failure (other 4xx, e.g. 422 REFERENCE_S2_INCONNUE).
 */
@Component
public class S3Client {

    public enum Result { DELIVERED, RETRY, PERMANENT_FAILURE }

    public record Outcome(Result result, String detail) {}

    static final String PRINCIPAL = "ms-certification-dm-ia";

    private final RestClient rest;
    private final S2Properties.S3 props;
    private final OAuth2AuthorizedClientManager clients;
    private final OAuth2AuthorizedClientService authorizedClients;

    public S3Client(S2Properties.S3 props, OAuth2AuthorizedClientManager clients,
                    OAuth2AuthorizedClientService authorizedClients) {
        this.props = props;
        this.clients = clients;
        this.authorizedClients = authorizedClients;
        Duration timeout = Duration.ofMillis(props.timeoutMs());
        // HTTP/1.1: the JDK's default h2c upgrade breaks POST bodies on plain-http servers inside the platform
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.rest = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return StringUtils.hasText(props.baseUrl());
    }

    public Outcome deliver(String incidentId, Map<String, Object> payload, String idempotencyKey) {
        String token;
        try {
            token = accessToken();
        } catch (RuntimeException e) {
            return new Outcome(Result.RETRY, "Service token unavailable from ms-identite-ins");
        }
        try {
            rest.post()
                    .uri(props.baseUrl() + props.decisionsPath(), incidentId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("Idempotency-Key", idempotencyKey)
                    .header(CorrelationIdFilter.HEADER, correlationId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            return new Outcome(Result.DELIVERED, null);
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            String detail = "S3 answered HTTP " + status + codeOf(e);
            if (status == 401) {
                // token rejected (expired or rotated keys): drop it, the next attempt fetches a new one
                authorizedClients.removeAuthorizedClient(props.clientRegistrationId(), PRINCIPAL);
                return new Outcome(Result.RETRY, detail);
            }
            if (status == 429 || status >= 500) return new Outcome(Result.RETRY, detail);
            return new Outcome(Result.PERMANENT_FAILURE, detail);
        } catch (ResourceAccessException e) {
            return new Outcome(Result.RETRY, "S3 unreachable or no answer within " + props.timeoutMs() + " ms");
        } catch (RestClientException e) {
            return new Outcome(Result.RETRY, "S3 call failed: " + e.getClass().getSimpleName());
        }
    }

    private String accessToken() {
        OAuth2AuthorizedClient client = clients.authorize(OAuth2AuthorizeRequest
                .withClientRegistrationId(props.clientRegistrationId()).principal(PRINCIPAL).build());
        if (client == null || client.getAccessToken() == null) throw new IllegalStateException("no token");
        return client.getAccessToken().getTokenValue();
    }

    /** Keeps the stable error code of S3's envelope (e.g. REFERENCE_S2_INCONNUE), never the whole body. */
    private static String codeOf(HttpStatusCodeException e) {
        String body = e.getResponseBodyAsString();
        var m = java.util.regex.Pattern.compile("\"code\"\\s*:\\s*\"([A-Z0-9_]{1,60})\"").matcher(body == null ? "" : body);
        return m.find() ? " " + m.group(1) : "";
    }

    private static String correlationId() {
        String id = MDC.get(CorrelationIdFilter.MDC_KEY);
        return id != null ? id : UUID.randomUUID().toString();
    }
}
