package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.g4.mscertificationdmia.outbox.S3DecisionDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Task 2.3 and 2.4: M2 exactly as S3 sends it (contract v2.3 §10.2) and the decisions sent back to S3 through the
 * outbox (§10.5), with S2's client_credentials token from the identity provider.
 */
class SuspensionM2IT extends IntegrationTestBase {

    private static final String API = "/api/v1/certification";

    @Autowired private S3DecisionDispatcher dispatcher;

    private static String incidentPath(String incidentId) {
        return "/api/v1/macert/incidents/" + incidentId + "/decisions-s2";
    }

    private static void stubS3(String incidentId, int status) {
        WIREMOCK.stubFor(WireMock.post(urlPathEqualTo(incidentPath(incidentId)))
                .willReturn(status == 200 ? okJson("{\"numero\":\"" + incidentId + "\"}")
                        : status(status).withHeader("Content-Type", "application/json")
                        .withBody("{\"code\":\"REFERENCE_S2_INCONNUE\",\"message\":\"x\"}")));
    }

    private static String m2Body(String incidentId, String aiId, String certificate, String gravite) {
        return """
                {"incident_id":"%s","ia_id":"%s","certificat_id":%s,"classe_risque":"ELEVE","gravite":"%s",
                 "etablissement_id":"CHU_TETOUAN","date_qualification":"2026-12-03T10:40:00Z",
                 "resume":"3 tumeurs confirmées non détectées"}
                """.formatted(incidentId, aiId, certificate == null ? "null" : "\"" + certificate + "\"", gravite);
    }

    private static MockHttpServletRequestBuilder m2(String token, String key, String body) {
        var request = post(API + "/incidents").contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) request = auth(request, token);
        if (key != null) request = request.header("Idempotency-Key", key);
        return request;
    }

    private static String newIncident() {
        return "INC-2026-" + System.nanoTime();
    }

    private List<LoggedRequest> deliveries(String incidentId) {
        return WIREMOCK.findAll(postRequestedFor(urlPathEqualTo(incidentPath(incidentId))));
    }

    @Test
    void m2OpensACaseIdempotentlyAndTheConfirmedSuspensionReachesS3AndTheRegistry() throws Exception {
        String aiId = newAiId();
        String certificate = certifiedAi(aiId);
        String incident = newIncident();
        stubS3(incident, 200);

        JsonNode first = perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "GRAVE")), 202);
        String reference = first.get("reference_s2").asText();
        assertThat(reference).matches("DOS-CERT-\\d{4}-\\d{3,}");

        // replay of the same notification: same reference, nothing created
        JsonNode replay = perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "GRAVE")), 202);
        assertThat(replay.get("reference_s2").asText()).isEqualTo(reference);
        assertThat(jdbc.queryForObject("select count(*) from suspension_case where incident_id = ?", Integer.class, incident))
                .isEqualTo(1);
        // same key with another payload is a conflict
        JsonNode conflict = perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "CRITIQUE")), 409);
        assertThat(conflict.get("code").asText()).isEqualTo("CONFLIT_IDEMPOTENCE");

        // EN_EXAMEN is delivered to S3 with S2's own service token and the stable Idempotency-Key
        dispatcher.dispatchDue();
        List<LoggedRequest> sent = deliveries(incident);
        assertThat(sent).hasSize(1);
        LoggedRequest enExamen = sent.get(0);
        assertThat(enExamen.getHeader("Authorization")).isEqualTo("Bearer s2-service-token");
        assertThat(enExamen.getHeader("Idempotency-Key")).isEqualTo(reference + "-EN_EXAMEN");
        JsonNode enExamenBody = json.readTree(enExamen.getBodyAsString());
        assertThat(enExamenBody.get("decision").asText()).isEqualTo("EN_EXAMEN");
        assertThat(enExamenBody.get("reference_s2").asText()).isEqualTo(reference);
        assertThat(enExamenBody.get("certificat_id").asText()).isEqualTo(certificate);
        assertThat(enExamenBody.get("ia_id").asText()).isEqualTo(aiId);
        WIREMOCK.verify(postRequestedFor(urlPathEqualTo("/oauth2/token"))
                .withRequestBody(WireMock.containing("grant_type=client_credentials")));

        // the committee sees the case and confirms the suspension
        String caseId = jdbc.queryForObject("select id::text from suspension_case where incident_id = ?", String.class, incident);
        JsonNode open = perform(auth(get(API + "/suspension-cases").param("status", "OPEN"), committee()), 200);
        assertThat(open.toString()).contains(incident);
        perform(auth(get(API + "/suspension-cases/" + caseId), agent()), 403);

        JsonNode resolved = perform(jsonPost(API + "/suspension-cases/" + caseId + "/resolution", committee(),
                Map.of("outcome", "CONFIRMED", "justification", "Défaut de détection confirmé.")), 200);
        assertThat(resolved.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(resolved.get("registryStatus").asText()).isEqualTo("SUSPENDED");
        perform(jsonPost(API + "/suspension-cases/" + caseId + "/resolution", committee(),
                Map.of("outcome", "MAINTAINED", "justification", "Twice.")), 409);

        JsonNode entry = perform(get(API + "/public/registry/" + aiId), 200);
        assertThat(entry.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(entry.get("suspendedAt").asText()).isNotBlank();

        dispatcher.dispatchDue();
        sent = deliveries(incident);
        assertThat(sent).hasSize(2);
        assertThat(sent.get(1).getHeader("Idempotency-Key")).isEqualTo(reference + "-SUSPENDU");
        assertThat(json.readTree(sent.get(1).getBodyAsString()).get("commentaire").asText())
                .isEqualTo("Défaut de détection confirmé.");

        JsonNode detail = perform(auth(get(API + "/suspension-cases/" + caseId), committee()), 200);
        assertThat(detail.get("s3Deliveries")).hasSize(2);
        assertThat(detail.get("s3Deliveries").get(1).get("status").asText()).isEqualTo("ACQUITTE");

        // a further incident on the suspended AI is recorded as already suspended and answered SUSPENDU
        String second = newIncident();
        stubS3(second, 200);
        perform(m2(s3Service(), second, m2Body(second, aiId, null, "CRITIQUE")), 202);
        assertThat(jdbc.queryForObject("select status from suspension_case where incident_id = ?", String.class, second))
                .isEqualTo("CONFIRMED");
        dispatcher.dispatchDue();
        assertThat(json.readTree(deliveries(second).get(0).getBodyAsString()).get("decision").asText()).isEqualTo("SUSPENDU");
    }

    @Test
    void maintainedDecisionKeepsTheCertification() throws Exception {
        String aiId = newAiId();
        String certificate = certifiedAi(aiId);
        String incident = newIncident();
        stubS3(incident, 200);
        perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "GRAVE")), 202);
        String caseId = jdbc.queryForObject("select id::text from suspension_case where incident_id = ?", String.class, incident);

        perform(jsonPost(API + "/suspension-cases/" + caseId + "/resolution", committee(),
                Map.of("outcome", "MAINTAINED", "justification", "Incident not caused by the AI.")), 200);

        assertThat(perform(get(API + "/public/registry/" + aiId), 200).get("status").asText()).isEqualTo("CERTIFIED");
        dispatcher.dispatchDue();
        assertThat(deliveries(incident)).extracting(r -> r.getHeader("Idempotency-Key"))
                .anyMatch(k -> k.endsWith("-MAINTENU"));
        assertThat(jdbc.queryForObject("select count(*) from decision where ai_id = ? and outcome = 'MAINTAINED'",
                Integer.class, aiId)).isEqualTo(1);
    }

    @Test
    void m2IsRefusedWhenTheCallerOrThePayloadIsWrong() throws Exception {
        String aiId = newAiId();
        String certificate = certifiedAi(aiId);
        String incident = newIncident();
        String body = m2Body(incident, aiId, certificate, "GRAVE");

        perform(m2(null, incident, body), 401);
        perform(m2(userToken("analyst-1", "ANALYSTE_CERT"), incident, body), 403);          // a user, not S3's service
        perform(m2(serviceToken("ms-ia-fraude"), incident, body), 403);                    // another service
        perform(m2(serviceToken("ms-entrepot-omop", "stats.read"), incident, body), 403);
        assertThat(perform(m2(s3Service(), null, body), 400).get("code").asText()).isEqualTo("VALIDATION_FAILED");
        perform(m2(s3Service(), "bad key with spaces", body), 400);

        // unknown field, wrong severity, missing date, mismatching certificate
        perform(m2(s3Service(), incident, body.replace("\"resume\"", "\"patient_name\":\"x\",\"resume\"")), 400);
        perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "FAIBLE")), 400);
        perform(m2(s3Service(), incident, body.replace("\"date_qualification\":\"2026-12-03T10:40:00Z\",", "")), 400);
        perform(m2(s3Service(), incident, m2Body(incident, aiId, "CERT-IA-1999-999", "GRAVE")), 400);

        // an AI without certification
        String unknown = newIncident();
        JsonNode error = perform(m2(s3Service(), unknown, m2Body(unknown, "ai-not-certified", null, "GRAVE")), 422);
        assertThat(error.get("code").asText()).isEqualTo("AUCUNE_CERTIFICATION_ACTIVE");

        assertThat(jdbc.queryForObject("select count(*) from suspension_case where ai_id = ?", Integer.class, aiId))
                .isZero();
    }

    @Test
    void deliveriesAreRetriedOnTransientErrorsAndStopOnPermanentRefusals() throws Exception {
        String aiId = newAiId();
        String certificate = certifiedAi(aiId);
        String incident = newIncident();
        stubS3(incident, 503);
        perform(m2(s3Service(), incident, m2Body(incident, aiId, certificate, "GRAVE")), 202);

        dispatcher.dispatchDue();
        Map<String, Object> row = jdbc.queryForMap(
                "select status, attempts, next_attempt_at > now() as later, last_error from s3_decision_outbox where incident_id = ?",
                incident);
        assertThat(row.get("status")).isEqualTo("EN_ATTENTE");
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(row.get("later")).isEqualTo(true);
        assertThat((String) row.get("last_error")).contains("503");

        // S3 is back but refuses the reference: permanent failure, no endless retry
        stubS3(incident, 422);
        // due one second ago: the database clock and the JVM clock may differ by a few microseconds
        jdbc.update("update s3_decision_outbox set next_attempt_at = now() - interval '1 second' where incident_id = ?",
                incident);
        dispatcher.dispatchDue();
        assertThat(jdbc.queryForObject("select status from s3_decision_outbox where incident_id = ?", String.class, incident))
                .isEqualTo("ECHEC");
        assertThat(jdbc.queryForObject("select last_error from s3_decision_outbox where incident_id = ?", String.class, incident))
                .contains("422").contains("REFERENCE_S2_INCONNUE");

        // an agent relaunches the failed delivery; this time S3 accepts it
        String caseId = jdbc.queryForObject("select id::text from suspension_case where incident_id = ?", String.class, incident);
        perform(auth(post(API + "/suspension-cases/" + caseId + "/s3-deliveries/retry"), researcher()), 403);
        assertThat(perform(auth(post(API + "/suspension-cases/" + caseId + "/s3-deliveries/retry"), agent()), 202)
                .get("requeued").asInt()).isEqualTo(1);
        stubS3(incident, 200);
        dispatcher.dispatchDue();
        assertThat(jdbc.queryForObject("select status from s3_decision_outbox where incident_id = ?", String.class, incident))
                .isEqualTo("ACQUITTE");
    }
}
