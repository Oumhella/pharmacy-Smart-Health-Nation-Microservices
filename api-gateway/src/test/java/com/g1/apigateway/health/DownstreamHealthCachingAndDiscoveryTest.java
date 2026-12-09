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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Verifies the default 5-second cache on {@link DownstreamHealthService} and {@code lb://}
 * resolution via Spring Cloud LoadBalancer when discovery mode is enabled.
 */
@SpringBootTest(properties = {
        "management.health.redis.enabled=false",
        "DOWNSTREAM_HEALTH_USE_DISCOVERY=true",
        "DOWNSTREAM_HEALTH_CACHE_TTL=5s",
        "DOWNSTREAM_HEALTH_TIMEOUT=2000ms"
})
@AutoConfigureWebTestClient
@ActiveProfiles("test")
class DownstreamHealthCachingAndDiscoveryTest {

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
        registry.add("HEALTH_IDENTITY_URI", () -> "lb://ms-identite-ins");
        registry.add("HEALTH_FACTURATION_URI", () -> "lb://ms-facturation-amo");
        registry.add("HEALTH_FRAUDE_URI", FRAUDE::baseUrl);
        registry.add("HEALTH_ENTREPOT_URI", ENTREPOT::baseUrl);
        registry.add("HEALTH_MACERT_URI", MACERT::baseUrl);
        registry.add("spring.cloud.discovery.client.simple.instances.ms-identite-ins[0].uri", IDENTITY::baseUrl);
        registry.add("spring.cloud.discovery.client.simple.instances.ms-facturation-amo[0].uri", FACTURATION::baseUrl);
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
    void resolvesEurekaServicesViaLbAndCachesSnapshotForFiveSeconds() {
        stubUp(IDENTITY, "{\"status\":\"UP\"}");
        stubUp(FACTURATION, "{\"status\":\"UP\"}");
        stubUp(FRAUDE, "{\"status\":\"UP\"}");
        stubUp(ENTREPOT, "{\"status\":\"ok\"}");
        stubUp(MACERT, "{\"status\":\"ok\"}");

        for (int i = 0; i < 3; i++) {
            client.get().uri("/actuator/health/services").exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .jsonPath("$.status").isEqualTo("UP")
                    .jsonPath("$.components.downstreamServices.details['ms-identite-ins'].status").isEqualTo("UP")
                    .jsonPath("$.components.downstreamServices.details['ms-facturation-amo'].status").isEqualTo("UP")
                    .jsonPath("$.components.downstreamServices.details['ms-ia-fraude'].status").isEqualTo("UP")
                    .jsonPath("$.components.downstreamServices.details['ms-macert-soc'].status").isEqualTo("UP")
                    .jsonPath("$.components.downstreamServices.details['ms-entrepot-omop'].status").isEqualTo("UP");
        }

        // Hit 3 times within cache-ttl (5s): each downstream is only probed once.
        IDENTITY.verify(1, getRequestedFor(urlEqualTo("/health")));
        FACTURATION.verify(1, getRequestedFor(urlEqualTo("/health")));
        FRAUDE.verify(1, getRequestedFor(urlEqualTo("/health")));
        ENTREPOT.verify(1, getRequestedFor(urlEqualTo("/health")));
        MACERT.verify(1, getRequestedFor(urlEqualTo("/health")));
    }

    private static void stubUp(WireMockServer server, String json) {
        server.stubFor(get(urlEqualTo("/health")).willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(json)));
    }

    private static WireMockServer startWireMock() {
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        return server;
    }
}
