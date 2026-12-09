package com.g1.apigateway.health;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/**
 * Integration tests for unified downstream health aggregation under
 * {@code /actuator/health/services} and {@code /actuator/health}.
 */
@SpringBootTest(properties = {
        "management.health.redis.enabled=false",
        "DOWNSTREAM_HEALTH_CACHE_TTL=0s",
        "DOWNSTREAM_HEALTH_TIMEOUT=1200ms"
})
@AutoConfigureWebTestClient
@ActiveProfiles("test")
class DownstreamHealthIntegrationTest {

    private static final WireMockServer IDENTITY = startWireMock();
    private static final WireMockServer FACTURATION = startWireMock();
    private static final WireMockServer FRAUDE = startWireMock();
    private static final WireMockServer ENTREPOT = startWireMock();
    private static final WireMockServer MACERT = startWireMock();

    @Autowired
    private WebTestClient client;

    @Autowired
    private DownstreamHealthService downstreamHealthService;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("HEALTH_IDENTITY_URI", IDENTITY::baseUrl);
        registry.add("HEALTH_FACTURATION_URI", FACTURATION::baseUrl);
        registry.add("HEALTH_FRAUDE_URI", FRAUDE::baseUrl);
        registry.add("HEALTH_ENTREPOT_URI", ENTREPOT::baseUrl);
        registry.add("HEALTH_MACERT_URI", MACERT::baseUrl);
    }

    @AfterAll
    static void stop() {
        IDENTITY.stop();
        FACTURATION.stop();
        FRAUDE.stop();
        ENTREPOT.stop();
        MACERT.stop();
    }

    @BeforeEach
    void resetAll() {
        downstreamHealthService.clearCache();
        IDENTITY.resetAll();
        FACTURATION.resetAll();
        FRAUDE.resetAll();
        ENTREPOT.resetAll();
        MACERT.resetAll();
    }

    @Test
    void servicesHealthIsPublicAndNormalizesOkToUp() {
        stubHealth(IDENTITY, "{\"status\":\"UP\",\"service\":\"ms-identite-ins\"}");
        stubHealth(FACTURATION, "{\"status\":\"UP\",\"service\":\"ms-facturation-amo\",\"port\":8002}");
        stubHealth(FRAUDE, "{\"status\":\"UP\",\"service\":\"ms-ia-fraude\",\"port\":8003}");
        stubHealth(ENTREPOT, "{\"status\":\"ok\",\"service\":\"ms-entrepot-omop\"}");
        stubHealth(MACERT, "{\"status\":\"ok\",\"service\":\"ms-macert-soc\"}");

        client.get().uri("/actuator/health/services").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-identite-ins'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-identite-ins'].latencyMs").isNumber()
                .jsonPath("$.components.downstreamServices.details['ms-facturation-amo'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-ia-fraude'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-macert-soc'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-entrepot-omop'].status").isEqualTo("UP");
    }

    @Test
    void degradedWhenOneDownstreamIsDownWithoutFailingGatewayOrLeakingUrls() {
        stubHealth(IDENTITY, "{\"status\":\"UP\",\"service\":\"ms-identite-ins\"}");
        FACTURATION.stubFor(get(urlEqualTo("/health")).willReturn(aResponse().withStatus(503)));
        stubHealth(FRAUDE, "{\"status\":\"UP\",\"service\":\"ms-ia-fraude\",\"port\":8003}");
        stubHealth(ENTREPOT, "{\"status\":\"ok\",\"service\":\"ms-entrepot-omop\"}");
        stubHealth(MACERT, "{\"status\":\"ok\",\"service\":\"ms-macert-soc\"}");

        String body = client.get().uri("/actuator/health/services").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body)
                .doesNotContain("localhost")
                .doesNotContain("127.0.0.1")
                .doesNotContain("http://")
                .doesNotContainIgnoringCase("exception")
                .doesNotContain(String.valueOf(FACTURATION.port()));

        client.get().uri("/actuator/health/services").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("DEGRADED")
                .jsonPath("$.components.downstreamServices.status").isEqualTo("DEGRADED")
                .jsonPath("$.components.downstreamServices.details['ms-identite-ins'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-facturation-amo'].status").isEqualTo("DOWN")
                .jsonPath("$.components.downstreamServices.details['ms-ia-fraude'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-macert-soc'].status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.details['ms-entrepot-omop'].status").isEqualTo("UP");

        // Root /actuator/health stays UP; details visible only when authorized.
        client.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");

        client.mutateWith(mockJwt()).get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components.downstreamServices.status").isEqualTo("DEGRADED")
                .jsonPath("$.components.downstreamServices.details['ms-facturation-amo'].status").isEqualTo("DOWN");

        // Kubernetes liveness and readiness stay UP.
        client.get().uri("/actuator/health/liveness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
        client.get().uri("/actuator/health/readiness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void slowDownstreamsAreProbedInParallelAndCutAtTimeout() {
        stubSlowHealth(IDENTITY, 3000);
        stubSlowHealth(FACTURATION, 3000);
        stubSlowHealth(FRAUDE, 3000);
        stubSlowHealth(ENTREPOT, 3000);
        stubSlowHealth(MACERT, 3000);

        long start = System.nanoTime();
        client.get().uri("/actuator/health/services").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("DEGRADED")
                .jsonPath("$.components.downstreamServices.details['ms-identite-ins'].status").isEqualTo("DOWN")
                .jsonPath("$.components.downstreamServices.details['ms-facturation-amo'].status").isEqualTo("DOWN")
                .jsonPath("$.components.downstreamServices.details['ms-ia-fraude'].status").isEqualTo("DOWN")
                .jsonPath("$.components.downstreamServices.details['ms-macert-soc'].status").isEqualTo("DOWN")
                .jsonPath("$.components.downstreamServices.details['ms-entrepot-omop'].status").isEqualTo("DOWN");
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        // Sequential 4 x 1200ms would take ~4800ms; parallel execution finishes near 1200ms (< 2600ms).
        assertThat(elapsed).isLessThan(Duration.ofMillis(2600));
    }

    private static void stubHealth(WireMockServer server, String json) {
        server.stubFor(get(urlEqualTo("/health")).willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(json)));
    }

    private static void stubSlowHealth(WireMockServer server, int delayMs) {
        server.stubFor(get(urlEqualTo("/health")).willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(delayMs)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"status\":\"UP\"}")));
    }

    private static WireMockServer startWireMock() {
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        return server;
    }
}
