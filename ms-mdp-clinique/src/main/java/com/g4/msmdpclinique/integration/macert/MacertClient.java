package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.config.MacertProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Posts one stored alert to S3's gate. The body is the text saved with the alert and the {@code Idempotency-Key}
 * is the alert id, so a resend is the same request S3 already knows (S3 doc §11.6).
 */
@Component
public class MacertClient {

    /** What the sender does next. */
    public enum Result {
        /** S3 accepted it (2xx). */
        SENT,
        /** Worth trying again later: 408, 429, 5xx, a timeout, no connection, or no token. */
        RETRY,
        /** S3 refused it for good (400, 403, 409, other 4xx), or 401 even with a fresh token. */
        REJECTED
    }

    public record Outcome(Result result, String detail) {
    }

    private static final MediaType JSON_UTF8 = new MediaType("application", "json", StandardCharsets.UTF_8);

    private final RestClient http;
    private final MacertTokenService tokens;
    private final MacertProperties properties;

    public MacertClient(@Qualifier(MacertHttpConfig.REST_CLIENT) RestClient http, MacertTokenService tokens,
            MacertProperties properties) {
        this.http = http;
        this.tokens = tokens;
        this.properties = properties;
    }

    public Outcome send(MacertAlert alert) {
        Outcome outcome = post(alert);
        if (outcome.detail() != null && outcome.detail().startsWith("401")) {
            // The cached token was refused (revoked or expired early): fetch a new one and try once more.
            tokens.invalidate();
            outcome = post(alert);
        }
        return outcome;
    }

    private Outcome post(MacertAlert alert) {
        String token;
        try {
            token = tokens.token();
        } catch (MacertTokenService.MacertTokenException e) {
            return new Outcome(Result.RETRY, e.getMessage());
        }
        try {
            return http.post()
                    .uri(properties.eventsUrl())
                    .headers(h -> {
                        h.setBearerAuth(token);
                        h.set("Idempotency-Key", alert.id());
                        h.set("X-Correlation-ID", UUID.randomUUID().toString());
                    })
                    .contentType(JSON_UTF8)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(alert.payload().getBytes(StandardCharsets.UTF_8))
                    .exchange((request, response) -> classify(response.getStatusCode()));
        } catch (RestClientException e) {
            return new Outcome(Result.RETRY, "no answer from S3: " + e.getMessage());
        }
    }

    private static Outcome classify(HttpStatusCode status) {
        int code = status.value();
        String detail = String.valueOf(code);
        if (status.is2xxSuccessful()) {
            return new Outcome(Result.SENT, detail);
        }
        if (code == 408 || code == 429 || status.is5xxServerError()) {
            return new Outcome(Result.RETRY, detail);
        }
        return new Outcome(Result.REJECTED, detail);
    }
}
