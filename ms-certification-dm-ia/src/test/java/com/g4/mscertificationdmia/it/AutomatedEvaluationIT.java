package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Option B (spec 4.2, 10.4): prediction endpoint, SSRF guards, background run, metrics, failure and retry. */
class AutomatedEvaluationIT extends IntegrationTestBase {

    private static final String API = "/api/v1/certification";

    /** The researcher's AI: predicts "positive" for every record (sensitivity 1, specificity 0). */
    private static void stubPredictor(String path, int status) {
        var response = status == 200
                ? WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"predictions\":[{{#each (jsonPath request.body '$.records') as |r|}}"
                        + "{\"id\":\"{{r.id}}\",\"label\":\"positive\",\"score\":0.9}{{#unless @last}},{{/unless}}{{/each}}]}")
                .withTransformers("response-template")
                : WireMock.aResponse().withStatus(status);
        WIREMOCK.stubFor(WireMock.post(urlPathEqualTo(path)).willReturn(response));
    }

    private JsonNode awaitStatus(String evaluationId, String expected) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        JsonNode current;
        do {
            current = perform(auth(get(API + "/evaluations/" + evaluationId), agent()), 200);
            if (current.get("status").asText().equals(expected)) return current;
            Thread.sleep(200);
        } while (Instant.now().isBefore(deadline));
        throw new AssertionError("Evaluation " + evaluationId + " stayed " + current.get("status").asText());
    }

    private JsonNode register(String dossierId, String url, String apiKey, int expected) throws Exception {
        return perform(auth(put(API + "/dossiers/" + dossierId + "/prediction-endpoint"), researcher())
                .contentType("application/json")
                .content(json.writeValueAsString(apiKey == null ? Map.of("url", url) : Map.of("url", url, "apiKey", apiKey))),
                expected);
    }

    @Test
    void automatedRunComputesMetricsBiasAndRobustnessThenCanBeFinalized() throws Exception {
        String aiId = newAiId();
        String dossierId = dossierInEvaluation(aiId, "MEDIUM");
        String path = "/predict/" + aiId;
        stubPredictor(path, 200);

        JsonNode registered = register(dossierId, WIREMOCK.baseUrl() + path, "secret-key-123", 200);
        assertThat(registered.get("apiKeyConfigured").asBoolean()).isTrue();
        assertThat(registered.toString()).doesNotContain("secret-key-123");
        // the key is stored encrypted, never in clear
        String meta = jdbc.queryForObject("select prediction_endpoint_meta::text from certification_dossier where id = ?::uuid",
                String.class, dossierId);
        assertThat(meta).contains("apiKeyCiphertext").doesNotContain("secret-key-123");
        // only the owner may register it
        perform(auth(put(API + "/dossiers/" + dossierId + "/prediction-endpoint"), otherResearcher())
                .contentType("application/json").content("{\"url\":\"https://example.org/p\"}"), 404);

        String testSetId = testSet(SMALL_TEST_SET, "sex");
        JsonNode created = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "AUTOMATED", "testSetId", testSetId)), 202);
        assertThat(created.get("status").asText()).isIn("RUNNING", "COMPLETED");

        JsonNode done = awaitStatus(created.get("id").asText(), "COMPLETED");
        assertThat(done.get("metrics").get("sensitivity").asDouble()).isEqualTo(1.0);
        assertThat(done.get("metrics").get("specificity").asDouble()).isEqualTo(0.0);
        assertThat(done.get("metrics").get("accuracy").asDouble()).isEqualTo(0.5);
        assertThat(done.get("metrics").get("records").asInt()).isEqualTo(6);
        assertThat(done.get("bias").get("attribute").asText()).isEqualTo("sex");
        assertThat(done.get("bias").get("groups").has("F")).isTrue();
        assertThat(done.get("robustness").get("perturbation").asText()).isEqualTo("gaussian_noise");
        assertThat(done.get("allThresholdsMet").asBoolean()).isFalse();   // specificity 0 < 0.85

        // the test records were sent with the researcher's key, labels never leave S2
        WIREMOCK.verify(postRequestedFor(urlPathEqualTo(path)).withHeader("X-Api-Key", equalTo("secret-key-123")));
        assertThat(WIREMOCK.findAll(postRequestedFor(urlPathEqualTo(path))))
                .allSatisfy(r -> assertThat(r.getBodyAsString()).doesNotContain("\"label\""));

        perform(auth(post(API + "/evaluations/" + created.get("id").asText() + "/finalize"), agent()), 200);
        assertThat(perform(auth(get(API + "/dossiers/" + dossierId), agent()), 200).get("status").asText())
                .isEqualTo("EVALUATED");
    }

    @Test
    void aFailingEndpointMarksTheRunFailedAndItCanBeRelaunched() throws Exception {
        String aiId = newAiId();
        String dossierId = dossierInEvaluation(aiId, "LOW");
        String path = "/predict/" + aiId;
        stubPredictor(path, 500);
        register(dossierId, WIREMOCK.baseUrl() + path, null, 200);

        String evaluationId = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "AUTOMATED", "testSetId", testSet(SMALL_TEST_SET))), 202).get("id").asText();
        JsonNode failed = awaitStatus(evaluationId, "FAILED");
        assertThat(failed.get("errorMessage").asText()).contains("HTTP 500");
        perform(auth(post(API + "/evaluations/" + evaluationId + "/finalize"), agent()), 409);

        stubPredictor(path, 200);
        perform(auth(post(API + "/evaluations/" + evaluationId + "/retry"), agent()), 202);
        awaitStatus(evaluationId, "COMPLETED");
        // a completed manual-or-automated run cannot be relaunched
        perform(auth(post(API + "/evaluations/" + evaluationId + "/retry"), agent()), 409);
    }

    @Test
    void predictionEndpointsPointingInsideTheNetworkAreRefused() throws Exception {
        String dossierId = dossierInEvaluation(newAiId(), "LOW");
        for (String url : new String[]{
                "http://example.org/predict",                 // not HTTPS
                "https://127.0.0.1/predict",                  // loopback
                "https://10.0.0.5/predict",                   // private network
                "https://169.254.169.254/latest/meta-data",   // cloud metadata
                "https://user:pw@example.org/predict",        // credentials in the URL
                "ftp://example.org/predict",
                "not a url"}) {
            JsonNode error = register(dossierId, url, null, 422);
            assertThat(error.get("code").asText()).as(url).isEqualTo("PREDICTION_ENDPOINT_INVALID");
        }
        assertThat(jdbc.queryForObject("select prediction_endpoint_url from certification_dossier where id = ?::uuid",
                String.class, dossierId)).isNull();
    }
}
