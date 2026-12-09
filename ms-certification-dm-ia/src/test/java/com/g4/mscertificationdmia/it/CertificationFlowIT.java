package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Tasks 2.1 and 2.2: manual evaluation, report, committee decision, public registry (spec 4.1, 4.2, 7.2). */
class CertificationFlowIT extends IntegrationTestBase {

    private static final String API = "/api/v1/certification";

    @Test
    void nominalPathFromEvaluationToPublicRegistry() throws Exception {
        String aiId = newAiId();
        String dossierId = dossierInEvaluation(aiId, "HIGH");
        String testSetId = testSet(SMALL_TEST_SET, "sex");

        JsonNode created = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 201);
        assertThat(created.get("status").asText()).isEqualTo("PLANNED");
        String evaluationId = created.get("id").asText();

        // the report does not exist before finalization
        perform(auth(get(API + "/evaluations/" + evaluationId + "/report"), agent()), 404);
        // finalize needs results first
        perform(auth(post(API + "/evaluations/" + evaluationId + "/finalize"), agent()), 409);

        JsonNode results = perform(auth(put(API + "/evaluations/" + evaluationId + "/results"), agent())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"metrics":{"accuracy":0.91,"sensitivity":0.88,"specificity":0.93,"f1":0.89},
                         "bias":{"attribute":"sex","groups":{"F":{"sensitivity":0.87},"M":{"sensitivity":0.89}},"maxGap":0.02},
                         "robustness":{"perturbation":"gaussian_noise","accuracy":0.86,"drop":0.05},
                         "notes":"Run on test set TS-2026-03."}
                        """), 200);
        assertThat(results.get("status").asText()).isEqualTo("COMPLETED");
        // HIGH thresholds: sensitivity 0.88 < 0.90 fails, the rest passes; indicators only
        assertThat(results.get("allThresholdsMet").asBoolean()).isFalse();
        assertThat(results.get("thresholdChecks")).hasSize(4);

        JsonNode finalized = perform(auth(post(API + "/evaluations/" + evaluationId + "/finalize"), agent()), 200);
        assertThat(finalized.get("status").asText()).isEqualTo("FINALIZED");

        JsonNode report = perform(auth(get(API + "/evaluations/" + evaluationId + "/report"), committee()), 200);
        assertThat(report.get("riskClass").asText()).isEqualTo("HIGH");
        assertThat(report.get("testSet").get("id").asText()).isEqualTo(testSetId);
        assertThat(report.get("allThresholdsMet").asBoolean()).isFalse();
        assertThat(report.toString()).doesNotContain("storageKey");

        JsonNode dossier = perform(auth(get(API + "/dossiers/" + dossierId), agent()), 200);
        assertThat(dossier.get("status").asText()).isEqualTo("EVALUATED");

        // results are frozen once finalized
        perform(auth(put(API + "/evaluations/" + evaluationId + "/results"), agent())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"metrics":{"sensitivity":0.99,"specificity":0.99},"bias":{"attribute":"sex","maxGap":0.0},
                         "robustness":{"perturbation":"noise","drop":0.0}}
                        """), 409);

        // the committee decides, the decision is versioned and the AI enters the public registry
        JsonNode decision = perform(jsonPost(API + "/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "CERTIFIED", "justification", "Human review: sensitivity gap accepted.")), 201);
        assertThat(decision.get("versionNo").asInt()).isEqualTo(1);
        assertThat(decision.get("certificateNumber").asText()).matches("CERT-IA-\\d{4}-\\d{3,}");
        assertThat(decision.get("nextRecertificationAt").asText()).isNotBlank();

        JsonNode entry = perform(get(API + "/public/registry/" + aiId), 200);          // no token
        assertThat(entry.get("status").asText()).isEqualTo("CERTIFIED");
        assertThat(entry.get("certificateNumber").asText()).isEqualTo(decision.get("certificateNumber").asText());
        assertThat(entry.get("riskClass").asText()).isEqualTo("HIGH");
        assertThat(entry.has("ownerUid")).isFalse();

        JsonNode search = perform(get(API + "/public/registry").param("q", aiId), 200);
        assertThat(search.get("totalElements").asInt()).isEqualTo(1);

        // the owner sees the decision history without the committee member's uid; another researcher gets 404
        JsonNode history = perform(auth(get(API + "/dossiers/" + dossierId + "/decisions"), researcher()), 200);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).has("decidedBy")).isFalse();
        perform(auth(get(API + "/dossiers/" + dossierId + "/decisions"), otherResearcher()), 404);

        JsonNode detail = perform(auth(get(API + "/dossiers/" + dossierId), researcher()), 200);
        assertThat(detail.get("status").asText()).isEqualTo("CERTIFIED");
        assertThat(detail.get("decisions")).hasSize(1);
        assertThat(detail.get("history").toString()).contains("EVALUATION_FINALIZED", "DECISION_RECORDED");

        // a final dossier cannot be decided again
        perform(jsonPost(API + "/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "REJECTED", "justification", "Again.")), 409);
    }

    @Test
    void rejectionClosesTheDossierWithoutRegistryEntry() throws Exception {
        String aiId = newAiId();
        String dossierId = dossierInEvaluation(aiId, "LOW");
        evaluateManually(dossierId, 0.5, 0.5);

        perform(jsonPost(API + "/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "REJECTED", "justification", "Sensitivity far below the LOW threshold.")), 201);

        perform(get(API + "/public/registry/" + aiId), 404);
        JsonNode detail = perform(auth(get(API + "/dossiers/" + dossierId), researcher()), 200);
        assertThat(detail.get("status").asText()).isEqualTo("REJECTED");
        assertThat(detail.get("decisions").get(0).get("justification").asText()).contains("LOW threshold");
    }

    @Test
    void evaluationAndDecisionRulesAreEnforced() throws Exception {
        String aiId = newAiId();
        String dossierId = dossierInEvaluation(aiId, "MEDIUM");
        String testSetId = testSet(SMALL_TEST_SET);

        // roles
        perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", researcher(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 403);
        perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", committee(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 403);
        perform(post(API + "/dossiers/" + dossierId + "/evaluations"), 401);

        // the committee cannot decide a dossier that is not EVALUATED
        perform(jsonPost(API + "/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "CERTIFIED", "justification", "Too early.")), 409);

        // retired test set
        String retired = testSet(SMALL_TEST_SET);
        perform(auth(post(API + "/test-sets/" + retired + "/retire"), agent()), 200);
        JsonNode error = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "MANUAL", "testSetId", retired)), 422);
        assertThat(error.get("code").asText()).isEqualTo("TEST_SET_RETIRED");

        // automated evaluation needs a prediction endpoint
        error = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "AUTOMATED", "testSetId", testSetId)), 422);
        assertThat(error.get("code").asText()).isEqualTo("PREDICTION_ENDPOINT_MISSING");

        String evaluationId = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 201).get("id").asText();
        // only one open evaluation at a time
        error = perform(jsonPost(API + "/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 409);
        assertThat(error.get("code").asText()).isEqualTo("EVALUATION_IN_PROGRESS");

        // validation: ratios between 0 and 1, sensitivity required
        perform(auth(put(API + "/evaluations/" + evaluationId + "/results"), agent())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"metrics":{"sensitivity":1.4,"specificity":0.9},"bias":{"attribute":"sex","maxGap":0.1},
                         "robustness":{"perturbation":"noise","drop":0.1}}
                        """), 400);
        perform(auth(put(API + "/evaluations/" + evaluationId + "/results"), agent())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"metrics":{"specificity":0.9},"bias":{"attribute":"sex","maxGap":0.1},
                         "robustness":{"perturbation":"noise","drop":0.1}}
                        """), 400);

        // a decision needs a justification
        perform(jsonPost(API + "/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "CERTIFIED", "justification", "  ")), 400);
        // the public registry is readable without token, unknown AI = 404
        perform(get(API + "/public/registry/does-not-exist"), 404);
    }

    @Test
    void decisionsAreAppendOnlyInTheDatabase() throws Exception {
        String aiId = newAiId();
        certifiedAi(aiId);
        assertThatThrownBy(() -> jdbc.update("update decision set justification = 'changed' where ai_id = ?", aiId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from decision where ai_id = ?", aiId))
                .hasMessageContaining("append-only");
    }
}
