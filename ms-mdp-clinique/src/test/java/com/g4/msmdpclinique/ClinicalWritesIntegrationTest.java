package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST Composition, MedicationRequest and AllergyIntolerance against a real MongoDB and security chain. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class ClinicalWritesIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String COMPOSITION = "/fhir/v1/mdp/Composition";
    private static final String PRESCRIPTION = "/fhir/v1/mdp/MedicationRequest";
    private static final String ALLERGY = "/fhir/v1/mdp/AllergyIntolerance";
    private static final String DOCTOR = "INPE000000042";
    private static final String OTHER_DOCTOR = "INPE000000099";
    private static final Instant START = Instant.parse("2026-12-05T09:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired PatientRepository patients;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void reset() {
        patients.deleteAll();
        consultations.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        patients.insert(new Patient("pat-001", "INS-0000000001", null, true, "Alaoui", "Salma", "F",
                LocalDate.of(1990, 5, 14), null, null, null, null, null,
                List.of(new Patient.Allergy("all-pat001-01", "Pénicilline", "allergy", "high", "active", null,
                        null, null)),
                List.of(), null));
        // cons-001 is the doctor's and holds an existing prescription; cons-002 is open; cons-003 cancelled.
        consultations.insert(consultation("cons-001", "finished", DOCTOR, List.of(
                new Consultation.Prescription("pres-108", "Amlodipine 5 mg", null, "1/jour", null, null, null,
                        null, LocalDate.of(2026, 11, 20), null, "active", List.of()))));
        consultations.insert(consultation("cons-002", "in-progress", DOCTOR, List.of()));
        consultations.insert(consultation("cons-003", "cancelled", OTHER_DOCTOR, List.of()));
    }

    // ---------------- Composition ----------------

    @Test
    void theAssignedDoctorRecordsTheReportAndAmendsItKeepingHistory() throws Exception {
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "final", "Première version"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", COMPOSITION + "/comp-cons002"))
                .andExpect(jsonPath("$.id").value("comp-cons002"))
                .andExpect(jsonPath("$.status").value("final"))
                .andExpect(jsonPath("$.section[0].text.div").value("Première version"));

        // A second report that is not an amendment changes nothing.
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "final", "Doublon"))
                .andExpect(status().isConflict());
        // Text starting with "$" is stored as written, not read as a field path by the update pipeline.
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "amended", "$status"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("amended"));
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "amended", "Troisième version"))
                .andExpect(status().isCreated());

        Consultation stored = stored("cons-002");
        assertThat(stored.compteRendu().sections()).extracting(Consultation.Section::text)
                .containsExactly("Troisième version");
        assertThat(stored.compteRendu().validatedBy()).isEqualTo(new Consultation.Validator(DOCTOR, "Nadia Benali"));
        assertThat(stored.status()).isEqualTo("in-progress");
        Document raw = mongo.findById("cons-002", Document.class, "consultations");
        assertThat(raw.getList("compte_rendu_history", Document.class))
                .extracting(version -> version.getList("sections", Document.class).get(0).getString("text"))
                .containsExactly("Première version", "$status");
        assertThat(raw.get("compte_rendu", Document.class)).containsKeys("validated_by", "validated_at")
                .doesNotContainKey("_class");

        mvc.perform(get(COMPOSITION).param("patient", "pat-001").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entry[0].resource.section[0].text.div").value("Troisième version"));

        assertThat(audits.findAll()).extracting(AuditEvent::action, AuditEvent::outcome, AuditEvent::reason)
                .containsExactly(
                        tuple("C", "0", "composition_created"),
                        tuple("C", "4", "report_already_exists"),
                        tuple("U", "0", "composition_amended"),
                        tuple("U", "0", "composition_amended"));
    }

    @Test
    void theReportAuthorMustBeTheCaller() throws Exception {
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "final", "x").replace(DOCTOR, OTHER_DOCTOR))
                .andExpect(status().isBadRequest());

        assertThat(stored("cons-002").compteRendu()).isNull();
        assertThat(audits.findAll()).extracting(AuditEvent::reason).containsExactly("author_mismatch");
    }

    // ---------------- MedicationRequest ----------------

    @Test
    void aPrescriptionIsNumberedAfterEveryStoredOneAndReadsBack() throws Exception {
        send(PRESCRIPTION, doctor(DOCTOR), prescription("cons-002"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", PRESCRIPTION + "/pres-109"))
                .andExpect(jsonPath("$.id").value("pres-109"))
                .andExpect(jsonPath("$.requester.reference").value("Practitioner/" + DOCTOR))
                .andExpect(jsonPath("$.dispenseRequest.expectedSupplyDuration.value").value(30.0))
                .andExpect(jsonPath("$.dispenseRequest.expectedSupplyDuration.unit").value("jours"));
        // A finished consultation still takes a discharge prescription.
        send(PRESCRIPTION, doctor(DOCTOR), prescription("cons-001"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("pres-110"));

        assertThat(stored("cons-002").prescriptions()).containsExactly(new Consultation.Prescription("pres-109",
                "Amlodipine 5 mg, comprimé", "C08CA01", "1 comprimé par jour", 30.0, "comprimé", 30, 2,
                LocalDate.of(2026, 12, 5), LocalDate.of(2027, 3, 5), "active", List.of()));
        Document raw = mongo.findById("cons-002", Document.class, "consultations")
                .getList("prescriptions", Document.class).get(0);
        assertThat(raw.getString("id")).isEqualTo("pres-109");
        assertThat(raw.getInteger("dureeTraitement")).isEqualTo(30);

        mvc.perform(get(PRESCRIPTION).param("patient", "pat-001").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entry[?(@.resource.id=='pres-109')].resource.dispenseRequest"
                        + ".expectedSupplyDuration.value").value(30.0))
                .andExpect(jsonPath("$.entry[?(@.resource.id=='pres-109')].resource.dispenseRequest"
                        + ".expectedSupplyDuration.unit").value("jours"));
        assertThat(audits.findAll()).first().satisfies(event -> {
            assertThat(event.scope()).isEqualTo("medicationrequest.write");
            assertThat(event.reason()).isEqualTo("medicationrequest_created");
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("MedicationRequest", "pres-109", "pat-001"));
        });
    }

    @Test
    void simultaneousPrescriptionsNeverShareAnId() throws Exception {
        assertThat(parallel(PRESCRIPTION, prescription("cons-002"))).containsOnly(201);

        assertThat(stored("cons-002").prescriptions()).extracting(Consultation.Prescription::id)
                .containsExactlyInAnyOrder("pres-109", "pres-110", "pres-111", "pres-112", "pres-113", "pres-114");
    }

    @Test
    void theRequesterMustBeTheCaller() throws Exception {
        String other = prescription("cons-002").replace("\"intent\"",
                "\"requester\":{\"reference\":\"Practitioner/" + OTHER_DOCTOR + "\"},\"intent\"");

        send(PRESCRIPTION, doctor(DOCTOR), other).andExpect(status().isBadRequest());

        assertThat(stored("cons-002").prescriptions()).isEmpty();
        assertThat(audits.findAll()).extracting(AuditEvent::reason).containsExactly("requester_mismatch");
    }

    // ---------------- AllergyIntolerance ----------------

    @Test
    void aDoctorWhoHasSeenThePatientRecordsAnAllergyByIdOrIns() throws Exception {
        send(ALLERGY, doctor(DOCTOR), allergy("pat-001"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", ALLERGY + "/all-pat001-02"))
                .andExpect(jsonPath("$.patient.reference").value("Patient/pat-001"))
                .andExpect(jsonPath("$.code.text").value("Aspirine"));
        send(ALLERGY, doctor(DOCTOR), allergy("INS-0000000001"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("all-pat001-03"));

        assertThat(patients.findById("pat-001").orElseThrow().allergies()).hasSize(3)
                .element(1).isEqualTo(new Patient.Allergy("all-pat001-02", "Aspirine", "allergy", "high", "active",
                        "Urticaire", "moderate", LocalDate.of(2026, 12, 5)));
        mvc.perform(get(ALLERGY).param("patient", "pat-001").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entry.length()").value(3));
        assertThat(audits.findAll()).allSatisfy(event -> {
            assertThat(event.reason()).isEqualTo("allergy_created");
            assertThat(event.entity().patientId()).isEqualTo("pat-001");
        });
    }

    @Test
    void simultaneousAllergiesNeverShareAnId() throws Exception {
        assertThat(parallel(ALLERGY, allergy("pat-001"))).containsOnly(201);

        assertThat(patients.findById("pat-001").orElseThrow().allergies()).extracting(Patient.Allergy::id)
                .doesNotHaveDuplicates().hasSize(7);
    }

    @Test
    void anAllergyNeedsAConsultationThatWasNotCancelled() throws Exception {
        // OTHER_DOCTOR only has the cancelled consultation; a third doctor has none.
        send(ALLERGY, doctor(OTHER_DOCTOR), allergy("pat-001")).andExpect(status().isForbidden());
        send(ALLERGY, doctor("INPE000000007"), allergy("pat-001")).andExpect(status().isForbidden());
        send(ALLERGY, doctor(DOCTOR), allergy("pat-999")).andExpect(status().isNotFound());

        assertThat(patients.findById("pat-001").orElseThrow().allergies()).hasSize(1);
        assertThat(audits.findAll()).extracting(AuditEvent::outcome, AuditEvent::reason).containsExactly(
                tuple("4", "no_prior_encounter"),
                tuple("4", "no_prior_encounter"),
                tuple("4", "patient_not_found"));
    }

    // ---------------- common rules ----------------

    @Test
    void otherRolesAreStoppedOnAllThreeRoutesAndAudited() throws Exception {
        for (String role : List.of("RECEPTIONNISTE", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            JwtRequestPostProcessor caller = jwt().jwt(token -> token.claim("uid", "42")
                    .claim("roles", List.of(role)).claim("inpe", DOCTOR));
            send(COMPOSITION, caller, report("cons-002", "final", "x")).andExpect(status().isForbidden());
            send(PRESCRIPTION, caller, prescription("cons-002")).andExpect(status().isForbidden());
            send(ALLERGY, caller, allergy("pat-001")).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        assertThat(stored("cons-002").compteRendu()).isNull();
        assertThat(stored("cons-002").prescriptions()).isEmpty();
        assertThat(patients.findById("pat-001").orElseThrow().allergies()).hasSize(1);
        assertThat(audits.findAll()).hasSize(12).allSatisfy(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("permission_denied");
            // The allergy body names the patient under "patient", not "subject".
            assertThat(event.entity().patientId()).isEqualTo("pat-001");
        });
        assertThat(audits.findAll()).extracting(AuditEvent::scope).containsOnly(
                "composition.write", "medicationrequest.write", "allergy.write");
    }

    @Test
    void consultationRulesApplyToReportsAndPrescriptions() throws Exception {
        send(COMPOSITION, doctor(OTHER_DOCTOR), report("cons-002", "final", "x").replace(DOCTOR, OTHER_DOCTOR))
                .andExpect(status().isForbidden());
        send(PRESCRIPTION, doctor(OTHER_DOCTOR), prescription("cons-002")).andExpect(status().isForbidden());
        send(PRESCRIPTION, doctor(OTHER_DOCTOR), prescription("cons-003")).andExpect(status().isConflict());
        send(COMPOSITION, doctor(OTHER_DOCTOR), report("cons-003", "final", "x").replace(DOCTOR, OTHER_DOCTOR))
                .andExpect(status().isConflict());
        send(PRESCRIPTION, doctor(DOCTOR), prescription("cons-999")).andExpect(status().isNotFound());
        send(COMPOSITION, doctor(DOCTOR), report("cons-002", "final", "x").replace("pat-001", "pat-999"))
                .andExpect(status().isBadRequest());

        assertThat(audits.findAll()).extracting(AuditEvent::outcome, AuditEvent::reason).containsExactly(
                tuple("4", "permission_denied"),
                tuple("4", "permission_denied"),
                tuple("4", "invalid_status_transition"),
                tuple("4", "invalid_status_transition"),
                tuple("4", "encounter_not_found"),
                tuple("4", "patient_mismatch"));
    }

    @Test
    void malformedBodiesAndMissingTokensWriteNothing() throws Exception {
        for (String url : List.of(COMPOSITION, PRESCRIPTION, ALLERGY)) {
            send(url, doctor(DOCTOR), "{").andExpect(status().isBadRequest());
            send(url, doctor(DOCTOR), "{\"resourceType\":\"Patient\"}").andExpect(status().isBadRequest());
            mvc.perform(post(url).contentType("application/fhir+json").content("{}"))
                    .andExpect(status().isUnauthorized());
        }
        assertThat(audits.count()).isZero();
    }

    // ---------------- helpers ----------------

    private ResultActions send(String url, JwtRequestPostProcessor caller, String body) throws Exception {
        return mvc.perform(post(url).with(caller).contentType("application/fhir+json").content(body));
    }

    private List<Integer> parallel(String url, String body) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Callable<Integer>> posts = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                posts.add(() -> send(url, doctor(DOCTOR), body).andReturn().getResponse().getStatus());
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : pool.invokeAll(posts)) {
                statuses.add(result.get());
            }
            return statuses;
        } finally {
            pool.shutdown();
        }
    }

    private Consultation stored(String id) {
        return consultations.findById(id).orElseThrow();
    }

    private static JwtRequestPostProcessor doctor(String inpe) {
        return jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN")).claim("inpe", inpe));
    }

    private static String report(String consultationId, String status, String text) {
        return """
                {"resourceType":"Composition","status":"%s",
                 "type":{"coding":[{"system":"http://loinc.org","code":"11488-4"}]},
                 "subject":{"reference":"Patient/pat-001"},"encounter":{"reference":"Encounter/%s"},
                 "author":[{"reference":"Practitioner/INPE000000042","display":"Nadia Benali"}],
                 "title":"Compte rendu de consultation",
                 "section":[{"title":"Conclusion","text":{"status":"generated","div":"%s"}}]}
                """.formatted(status, consultationId, text);
    }

    private static String prescription(String consultationId) {
        return """
                {"resourceType":"MedicationRequest","status":"active","intent":"order",
                 "medicationCodeableConcept":{"text":"Amlodipine 5 mg, comprimé",
                   "coding":[{"system":"http://www.whocc.no/atc","code":"C08CA01"}]},
                 "subject":{"reference":"Patient/pat-001"},"encounter":{"reference":"Encounter/%s"},
                 "dosageInstruction":[{"text":"1 comprimé par jour"}],
                 "dispenseRequest":{"validityPeriod":{"start":"2026-12-05","end":"2027-03-05"},
                   "numberOfRepeatsAllowed":2,"quantity":{"value":30,"unit":"comprimé"},
                   "expectedSupplyDuration":{"value":30,"unit":"d"}}}
                """.formatted(consultationId);
    }

    private static String allergy(String patient) {
        return """
                {"resourceType":"AllergyIntolerance","clinicalStatus":{"coding":[{"code":"active"}]},
                 "type":"allergy","criticality":"high","code":{"text":"Aspirine"},
                 "patient":{"reference":"Patient/%s"},"recordedDate":"2026-12-05",
                 "reaction":[{"manifestation":[{"text":"Urticaire"}],"severity":"moderate"}]}
                """.formatted(patient);
    }

    private static Consultation consultation(String id, String status, String inpe,
                                             List<Consultation.Prescription> prescriptions) {
        return new Consultation(id, "pat-001", status, "AMB", null, "Contrôle", START, null,
                new Consultation.Doctor(inpe, "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                List.of(), List.of(), List.of(), prescriptions, null, List.of());
    }
}
