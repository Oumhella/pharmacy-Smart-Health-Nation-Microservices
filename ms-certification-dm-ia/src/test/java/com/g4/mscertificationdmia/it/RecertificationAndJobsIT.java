package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.g4.mscertificationdmia.scheduler.ComplementExpiryJob;
import com.g4.mscertificationdmia.scheduler.RecertificationJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Task 2.5 (spec 4.3, 4.5, 9.6): automatic and manual re-certification, complement expiry. */
class RecertificationAndJobsIT extends IntegrationTestBase {

    private static final String API = "/api/v1/certification";

    @Autowired private RecertificationJob recertificationJob;
    @Autowired private ComplementExpiryJob complementExpiryJob;

    private String recertDossier(String aiId) {
        return jdbc.queryForObject("select id::text from certification_dossier where ai_id = ? and type = 'RECERTIFICATION' "
                + "and status = 'IN_EVALUATION'", String.class, aiId);
    }

    @Test
    void dueEntryGetsExactlyOneRecertificationDossierAndAFailedRecertificationSuspendsIt() throws Exception {
        String aiId = newAiId();
        String certificate = certifiedAi(aiId);
        JsonNode entry = perform(get(API + "/public/registry/" + aiId), 200);
        assertThat(LocalDate.parse(entry.get("nextRecertificationAt").asText()))
                .isEqualTo(LocalDate.parse(entry.get("certifiedAt").asText()).plusMonths(24));

        // the 24 months are over
        jdbc.update("update registry_entry set next_recertification_at = current_date - 1 where ai_id = ?", aiId);
        recertificationJob.run();
        recertificationJob.run();                                    // idempotent: a second run creates nothing
        assertThat(jdbc.queryForObject("select count(*) from certification_dossier where ai_id = ? and type = 'RECERTIFICATION'",
                Integer.class, aiId)).isEqualTo(1);

        String recertId = recertDossier(aiId);
        JsonNode detail = perform(auth(get(API + "/dossiers/" + recertId), agent()), 200);
        assertThat(detail.get("status").asText()).isEqualTo("IN_EVALUATION");
        assertThat(detail.get("previousDossierId").asText()).isNotBlank();
        assertThat(detail.get("documents")).hasSize(3);              // carried over from the certified dossier
        assertThat(detail.get("history").toString()).contains("RECERTIFICATION_STARTED");

        // the evaluator's evaluation re-reads S1 (M1) with their own token: the job itself never calls S1
        int s1Reads = WIREMOCK.findAll(getRequestedFor(urlPathEqualTo("/api/v1/ai-grc/ai-systems/" + aiId))).size();
        evaluateManually(recertId, 0.4, 0.4);
        assertThat(WIREMOCK.findAll(getRequestedFor(urlPathEqualTo("/api/v1/ai-grc/ai-systems/" + aiId))))
                .hasSize(s1Reads + 1);
        WIREMOCK.verify(getRequestedFor(urlPathEqualTo("/api/v1/ai-grc/ai-systems/" + aiId))
                .withHeader("Authorization", WireMock.containing("Bearer ")));

        perform(jsonPost(API + "/dossiers/" + recertId + "/decision", committee(),
                Map.of("outcome", "REJECTED", "justification", "Performance degraded.")), 201);
        entry = perform(get(API + "/public/registry/" + aiId), 200);
        assertThat(entry.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(entry.get("certificateNumber").asText()).isEqualTo(certificate);
        assertThat(jdbc.queryForObject("select suspension_reason from registry_entry where ai_id = ?", String.class, aiId))
                .isEqualTo("RECERTIFICATION_FAILED");

        // a suspended entry is not picked up by the job
        jdbc.update("update registry_entry set next_recertification_at = current_date - 1 where ai_id = ?", aiId);
        recertificationJob.run();
        assertThat(jdbc.queryForObject("select count(*) from certification_dossier where ai_id = ? and type = 'RECERTIFICATION'",
                Integer.class, aiId)).isEqualTo(1);
    }

    @Test
    void manualRecertificationIsTheWayOutOfASuspension() throws Exception {
        String aiId = newAiId();
        certifiedAi(aiId);
        jdbc.update("update registry_entry set status = 'SUSPENDED', suspended_at = now(), suspension_reason = 'INCIDENT_GRAVE' "
                + "where ai_id = ?", aiId);

        perform(auth(post(API + "/registry/" + aiId + "/recertification"), researcher()), 403);
        JsonNode started = perform(auth(post(API + "/registry/" + aiId + "/recertification"), committee()), 202);
        assertThat(started.get("type").asText()).isEqualTo("RECERTIFICATION");
        assertThat(started.get("status").asText()).isEqualTo("IN_EVALUATION");
        // only one active dossier per AI
        perform(auth(post(API + "/registry/" + aiId + "/recertification"), agent()), 409);
        perform(auth(post(API + "/registry/unknown-ai/recertification"), agent()), 404);

        String recertId = started.get("id").asText();
        evaluateManually(recertId, 0.97, 0.96);
        JsonNode decision = perform(jsonPost(API + "/dossiers/" + recertId + "/decision", committee(),
                Map.of("outcome", "CERTIFIED", "justification", "New evaluation passed.")), 201);
        assertThat(decision.get("versionNo").asInt()).isEqualTo(2);

        JsonNode entry = perform(get(API + "/public/registry/" + aiId), 200);
        assertThat(entry.get("status").asText()).isEqualTo("CERTIFIED");
        assertThat(entry.has("suspendedAt")).isFalse();
        assertThat(LocalDate.parse(entry.get("nextRecertificationAt").asText()))
                .isEqualTo(LocalDate.parse(entry.get("certifiedAt").asText()).plusMonths(24));
    }

    @Test
    void anUnansweredComplementExpiresTheDossier() throws Exception {
        String aiId = newAiId();
        stubS1(aiId, "LOW", "REGISTERED", RESEARCHER);
        String id = perform(jsonPost(API + "/dossiers", researcher(), Map.of("aiId", aiId)), 201).get("id").asText();
        upload(id, "TECHNICAL_DOC", "tech.pdf", "%PDF-1.4 doc".getBytes());
        upload(id, "INTERNAL_TEST_RESULTS", "results.json", "{}".getBytes());
        perform(auth(post(API + "/dossiers/" + id + "/submit"), researcher()), 200);
        perform(auth(post(API + "/dossiers/" + id + "/claim"), agent()), 200);
        perform(jsonPost(API + "/dossiers/" + id + "/complements", agent(), Map.of("message", "Add the audit.")), 201);

        assertThat(complementExpiryJob.run()).isZero();               // deadline not reached
        jdbc.update("update complement_request set due_at = now() - interval '1 hour' where dossier_id = ?::uuid", id);
        assertThat(complementExpiryJob.run()).isGreaterThanOrEqualTo(1);

        JsonNode detail = perform(auth(get(API + "/dossiers/" + id), researcher()), 200);
        assertThat(detail.get("status").asText()).isEqualTo("EXPIRED");
        assertThat(detail.get("history").toString()).contains("DOSSIER_EXPIRED");
        // a final dossier can no longer be submitted
        perform(auth(post(API + "/dossiers/" + id + "/submit"), researcher()), 409);
    }
}
