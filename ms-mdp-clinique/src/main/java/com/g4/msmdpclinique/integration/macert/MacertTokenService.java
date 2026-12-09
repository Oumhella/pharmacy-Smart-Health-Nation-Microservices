package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.config.MacertProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * The service token S3 expects: {@code client_credentials} with HTTP Basic, from the G1 token endpoint through
 * the gateway (conventions.md §3). Kept until shortly before it expires; dropped when S3 answers 401.
 */
@Component
public class MacertTokenService {

    private static final Duration REFRESH_MARGIN = Duration.ofSeconds(30);
    private static final long DEFAULT_LIFETIME_SECONDS = 300;

    private record Cached(String token, Instant refreshAt) {
    }

    private final RestClient http;
    private final MacertProperties properties;
    private final Clock clock;
    private Cached cached;

    public MacertTokenService(@Qualifier(MacertHttpConfig.REST_CLIENT) RestClient http,
            MacertProperties properties, Clock clock) {
        this.http = http;
        this.properties = properties;
        this.clock = clock;
    }

    /** A valid access token, fetched if there is none or it is about to expire. */
    public synchronized String token() {
        Instant now = clock.instant();
        if (cached != null && now.isBefore(cached.refreshAt())) {
            return cached.token();
        }
        cached = fetch(now);
        return cached.token();
    }

    public synchronized void invalidate() {
        cached = null;
    }

    private Cached fetch(Instant now) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<String, Object> body;
        try {
            body = http.post()
                    .uri(properties.tokenUri())
                    .headers(h -> h.setBasicAuth(encoded(properties.clientId()), encoded(properties.clientSecret())))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() { });
        } catch (RestClientException e) {
            throw new MacertTokenException("token request failed: " + e.getMessage(), e);
        }
        Object token = body == null ? null : body.get("access_token");
        if (!(token instanceof String value) || value.isBlank()) {
            throw new MacertTokenException("token response has no access_token", null);
        }
        long lifetime = body.get("expires_in") instanceof Number n ? n.longValue() : DEFAULT_LIFETIME_SECONDS;
        Instant refreshAt = now.plusSeconds(lifetime).minus(REFRESH_MARGIN);
        return new Cached(value, refreshAt);
    }

    /** RFC 6749 §2.3.1: form-encoded inside Basic, or the server reads a {@code +} in a secret as a space. */
    private static String encoded(String credential) {
        return URLEncoder.encode(credential, StandardCharsets.UTF_8);
    }

    /** The token could not be obtained; the alert stays queued and is tried again later. */
    public static class MacertTokenException extends RuntimeException {
        public MacertTokenException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
