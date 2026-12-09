package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST Observation against a real MongoDB, behind the real security chain. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class ObservationCreateIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String URL = "/fhir/v1/mdp/Observation";
    private static final String DOCTOR = "INPE000000042";
    private static final String OTHER_DOCTOR = "INPE000000099";
    private static final Instant START = Instant.parse("2026-12-05T09:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        // cons-001 has no doctor yet. The others are the doctor's: open, finished and cancelled.
        consultations.insert(consultation("cons-001", "arrived", null, List.of()));
        consultations.insert(consultation("cons-002", "in-progress", DOCTOR, List.of()));
        consultations.insert(consultation("cons-003", "finished", DOCTOR, List.of()));
        consultations.insert(consultation("cons-004", "cancelled", DOCTOR, List.of()));
    }

    @Test
    void theAssignedDoctorAddsAnObservation() throws Exception {
        send(doctor(DOCTOR), body("cons-002"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", URL + "/obs-cons002-01"))
                .andExpect(jsonPath("$.resourceType").value("Observation"))
                .andExpect(jsonPath("$.id").value("obs-cons002-01"))
                .andExpect(jsonPath("$.status").value("final"))
                .andExpect(jsonPath("$.subject.reference").value("Patient/pat-001"))
                .andExpect(jsonPath("$.encounter.reference").value("Encounter/cons-002"))
                .andExpect(jsonPath("$.valueQuantity.value").value(72));

        Consultation stored = stored("cons-002");
        assertThat(stored.observations()).containsExactly(new Consultation.Observation("obs-cons002-01", "8867-4",
                "Heart rate", "vital-signs", 72, "/min", Instant.parse("2026-12-05T09:05:00Z")));
        // Nothing else on the consultation moves.
        assertThat(stored.status()).isEqualTo("in-progress");
        assertThat(stored.doctor().inpe()).isEqualTo(DOCTOR);
        assertThat(stored.motif()).isEqualTo("Contrôle");
        // The embedded id is stored as "id", as the read side and the next numbering expect it.
        Document raw = mongo.findById("cons-002", Document.class, "consultations");
        assertThat(raw.getList("observations", Document.class).get(0).getString("id")).isEqualTo("obs-cons002-01");

        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("C");
            assertThat(event.outcome()).isEqualTo("0");
            assertThat(event.scope()).isEqualTo("observation.write");
            assertThat(event.reason()).isEqualTo("observation_created");
            assertThat(event.agent().role()).isEqualTo("MEDECIN");
            assertThat(event.agent().identity()).isEqualTo("9");
            assertThat(event.agent().inpe()).isEqualTo(DOCTOR);
            assertThat(event.entity())
                    .isEqualTo(new AuditEvent.EntityRef("Observation", "obs-cons002-01", "pat-001"));
        });
    }

    @Test
    void aFinishedConsultationStillTakesALateResult() throws Exception {
        send(doctor(DOCTOR), body("cons-003")).andExpect(status().isCreated());

        assertThat(stored("cons-003").status()).isEqualTo("finished");
        assertThat(stored("cons-003").observations()).hasSize(1);
    }

    @Test
    void numberingFollowsTheHighestStoredIdNotTheCount() throws Exception {
        consultations.save(consultation("cons-002", "in-progress", DOCTOR, List.of(
                observation("obs-cons002-03"), observation("something-else"))));

        send(doctor(DOCTOR), body("cons-002"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("obs-cons002-04"));
        send(doctor(DOCTOR), body("cons-002"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("obs-cons002-05"));

        assertThat(stored("cons-002").observations()).extracting(Consultation.Observation::id)
                .containsExactly("obs-cons002-03", "something-else", "obs-cons002-04", "obs-cons002-05");
    }

    @Test
    void aConsultationStoredWithoutTheArrayGetsOne() throws Exception {
        consultations.save(consultation("cons-002", "in-progress", DOCTOR, null));

        send(doctor(DOCTOR), body("cons-002")).andExpect(status().isCreated());

        assertThat(stored("cons-002").observations()).hasSize(1);
    }

    @Test
    void simultaneousWritesNeverShareAnId() throws Exception {
        int writers = 6;
        ExecutorService pool = Executors.newFixedThreadPool(writers);
        try {
            List<Callable<Integer>> posts = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                posts.add(() -> send(doctor(DOCTOR), body("cons-002")).andReturn().getResponse().getStatus());
            }
            for (Future<Integer> result : pool.invokeAll(posts)) {
                assertThat(result.get()).isEqualTo(201);
            }
        } finally {
            pool.shutdown();
        }

        assertThat(stored("cons-002").observations()).extracting(Consultation.Observation::id)
                .containsExactlyInAnyOrder("obs-cons002-01", "obs-cons002-02", "obs-cons002-03",
                        "obs-cons002-04", "obs-cons002-05", "obs-cons002-06");
    }

    @Test
    void aDoctorCannotWriteOnSomeoneElsesConsultationOrAnUnassignedOne() throws Exception {
        send(doctor(OTHER_DOCTOR), body("cons-002"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(doctor(DOCTOR), body("cons-001")).andExpect(status().isForbidden());
        // A MEDECIN token without an inpe claim is nobody's doctor.
        send(jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN"))), body("cons-002"))
                .andExpect(status().isForbidden());
        // Nor learn the patient or the state of a consultation that is not theirs.
        send(doctor(OTHER_DOCTOR), body("cons-004").replace("pat-001", "pat-999"))
                .andExpect(status().isForbidden());

        assertThat(stored("cons-002").observations()).isEmpty();
        assertThat(audits.findAll()).hasSize(4).allSatisfy(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("permission_denied");
        });
    }

    @Test
    void otherRolesAndMachinesAreStoppedByTheFilterAndAudited() throws Exception {
        for (String role : List.of("RECEPTIONNISTE", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            send(jwt().jwt(token -> token.claim("uid", "42").claim("roles", List.of(role))), body("cons-002"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.path").value(URL));
        }
        send(jwt().jwt(token -> token.subject("g5-client").claim("scope", "stats.read")), body("cons-002"))
                .andExpect(status().isForbidden());
        // An encoded path reaches the same controller, so it must meet the same check.
        mvc.perform(post(URI.create("/fhir/v1/mdp/%4Fbservation"))
                        .with(jwt().jwt(token -> token.claim("uid", "42").claim("roles", List.of("PATIENT"))))
                        .contentType("application/fhir+json").content(body("cons-002")))
                .andExpect(status().isForbidden());

        assertThat(stored("cons-002").observations()).isEmpty();
        assertThat(audits.findAll()).hasSize(6).allSatisfy(event -> {
            assertThat(event.action()).isEqualTo("C");
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.scope()).isEqualTo("observation.write");
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Observation", null, "pat-001"));
        });
    }

    @Test
    void aCancelledConsultationIsLockedAndTheSubjectMustMatch() throws Exception {
        send(doctor(DOCTOR), body("cons-004"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATA_CONFLICT"));
        send(doctor(DOCTOR), body("cons-002").replace("pat-001", "pat-999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        send(doctor(DOCTOR), body("cons-999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(stored("cons-002").observations()).isEmpty();
        assertThat(stored("cons-004").observations()).isEmpty();
        assertThat(audits.findAll()).extracting(AuditEvent::outcome, AuditEvent::reason).containsExactly(
                tuple("4", "invalid_status_transition"),
                tuple("4", "patient_mismatch"),
                tuple("4", "encounter_not_found"));
    }

    @Test
    void malformedRequestsAreRejectedWithoutAudit() throws Exception {
        for (String body : List.of(
                "{",
                "{\"resourceType\":\"Observation\"}",
                body("cons-002").replace("vital-signs", "other"),
                body("cons-002").replace("\"value\":72,", ""),
                body("cons-002").replace("Encounter/cons-002", "cons-002"))) {
            send(doctor(DOCTOR), body).andExpect(status().isBadRequest());
        }

        assertThat(stored("cons-002").observations()).isEmpty();
        assertThat(audits.count()).isZero();
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(post(URL).contentType("application/fhir+json").content(body("cons-002")))
                .andExpect(status().isUnauthorized());
        assertThat(audits.count()).isZero();
    }

    private ResultActions send(JwtRequestPostProcessor caller, String body) throws Exception {
        return mvc.perform(post(URL).with(caller).contentType("application/fhir+json").content(body));
    }

    private Consultation stored(String id) {
        return consultations.findById(id).orElseThrow();
    }

    private static String body(String consultationId) {
        return """
                {"resourceType":"Observation","status":"final",
                 "category":[{"coding":[{"code":"vital-signs"}]}],
                 "code":{"coding":[{"code":"8867-4","display":"Heart rate"}]},
                 "subject":{"reference":"Patient/pat-001"},
                 "encounter":{"reference":"Encounter/%s"},
                 "effectiveDateTime":"2026-12-05T10:05:00+01:00",
                 "valueQuantity":{"value":72,"unit":"/min"}}
                """.formatted(consultationId);
    }

    private static JwtRequestPostProcessor doctor(String inpe) {
        return jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN")).claim("inpe", inpe));
    }

    private static Consultation.Observation observation(String id) {
        return new Consultation.Observation(id, "8867-4", "Heart rate", "vital-signs", 70, "/min", START);
    }

    private static Consultation consultation(String id, String status, String inpe,
                                             List<Consultation.Observation> observations) {
        return new Consultation(id, "pat-001", status, "AMB", null, "Contrôle", START, null,
                inpe == null ? null : new Consultation.Doctor(inpe, "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                observations, List.of(), List.of(), List.of(), null, List.of());
    }
}
