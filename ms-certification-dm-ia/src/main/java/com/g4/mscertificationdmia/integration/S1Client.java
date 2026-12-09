package com.g4.mscertificationdmia.integration;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.api.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** M1: reads an AI from S1 with the caller's own token. Never writes to S1. */
@Component
public class S1Client {

    private static final Logger log = LoggerFactory.getLogger(S1Client.class);
    private static final String PATH = "/api/v1/ai-grc/ai-systems/{aiId}";

    private final RestClient rest;
    private final S1Properties props;

    public S1Client(RestClient s1RestClient, S1Properties props) {
        this.rest = s1RestClient;
        this.props = props;
    }

    /**
     * @throws ApiException 404 NOT_FOUND (unknown aiId), 401/403 (token not accepted by S1),
     *                      503 S1_UNAVAILABLE (timeout, 5xx after retry, or unusable response)
     */
    public S1AiSystem get(String aiId, String bearerToken) {
        if (aiId == null || aiId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "aiId is required.");
        }
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);

        for (int attempt = 0; attempt <= props.retries(); attempt++) {
            try {
                var request = rest.get().uri(PATH, aiId)     // template variable: the id is URL-encoded
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                        .accept(MediaType.APPLICATION_JSON);
                if (correlationId != null) {
                    request.header(CorrelationIdFilter.HEADER, correlationId);
                }
                S1AiSystem ai = request.retrieve().body(S1AiSystem.class);
                if (ai == null || ai.aiId() == null) {
                    log.error("S1 returned an empty or unusable body for an AI read");
                    break;
                }
                return ai;
            } catch (HttpClientErrorException e) {
                throw mapClientError(e);
            } catch (HttpServerErrorException | ResourceAccessException e) {
                // 5xx, timeout or connection error: worth one more try
                log.warn("S1 call failed (attempt {}/{}): {}", attempt + 1, props.retries() + 1,
                        e.getClass().getSimpleName());
            } catch (RestClientException e) {
                log.error("S1 response could not be processed: {}", e.getClass().getSimpleName());
                break;
            }
        }
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "S1_UNAVAILABLE",
                "The AI registry (S1) is not available right now.");
    }

    private ApiException mapClientError(HttpClientErrorException e) {
        return switch (e.getStatusCode().value()) {
            case 404 -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Unknown AI.");
            case 401 -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                    "Missing, expired or invalid token.");
            case 403 -> new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied.");
            default -> {
                log.error("S1 answered an unexpected {} on an AI read", e.getStatusCode().value());
                yield new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "S1_UNAVAILABLE",
                        "The AI registry (S1) is not available right now.");
            }
        };
    }
}
