package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.kafka.TopicAProducer;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The patient's consent toggle: who may read or flip it, what is stored and what the journal keeps. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class ResearchConsentIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String SALMA = "INS-0000000001";
    private static final String OMAR = "INS-0000000002";
    private static final Instant BEFORE = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired PatientRepository patients;
    @Autowired AuditEventRepository audits;

    @MockitoBean TopicAProducer topicA;

    @BeforeEach
    void reset() {
        patients.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        patients.insert(patient("pat-001", SALMA));
        patients.insert(patient("pat-002", OMAR));
    }

    @Test
    void aPatientGivesAndWithdrawsTheirConsent() throws Exception {
        toggle(SALMA, "{\"granted\":true}", patientToken(SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ins").value(SALMA))
                .andExpect(jsonPath("$.granted").value(true))
                .andExpect(jsonPath("$.updated_by").value("patient"))
                .andExpect(jsonPath("$.updated_at").isString());
        assertThat(consent("pat-001").granted()).isTrue();
        assertThat(consent("pat-001").updatedAt()).isAfter(BEFORE);
        // The stored names are those of the reference.
        Document raw = mongo.findById("pat-001", Document.class, "patients");
        assertThat(raw.get("research_consent", Document.class)).containsKeys("granted", "updated_at", "updated_by");
        assertThat(raw).doesNotContainKey("researchConsent");

        toggle(SALMA, "{\"granted\":false}", patientToken(SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(false));
        assertThat(consent("pat-001").granted()).isFalse();

        assertThat(consent("pat-002").updatedAt()).isEqualTo(BEFORE);
        assertThat(audits.findAll())
                .extracting(AuditEvent::action, AuditEvent::outcome, AuditEvent::scope, AuditEvent::reason,
                        event -> event.entity().patientId(), event -> event.agent().identity(),
                        event -> event.agent().role())
                .containsExactlyInAnyOrder(
                        tuple("U", "0", "consent.write", "research_consent_granted", "pat-001", "3", "PATIENT"),
                        tuple("U", "0", "consent.write", "research_consent_revoked", "pat-001", "3", "PATIENT"));
        // Consent only gates later dossier changes: the toggle itself publishes nothing.
        verifyNoInteractions(topicA);
    }

    @Test
    void aPatientCannotTouchAnotherDossier() throws Exception {
        toggle(OMAR, "{\"granted\":true}", patientToken(SALMA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // An INS with no dossier is refused alike, as is a token that names no INS.
        toggle("INS-0000000099", "{\"granted\":true}", patientToken(SALMA)).andExpect(status().isForbidden());
        toggle(SALMA, "{\"granted\":true}", user("3", Map.of(), "PATIENT")).andExpect(status().isForbidden());

        assertThat(consent("pat-001").granted()).isFalse();
        assertThat(consent("pat-002").granted()).isFalse();
        assertThat(audits.findAll())
                .extracting(AuditEvent::action, AuditEvent::outcome, AuditEvent::reason,
                        event -> event.entity().patientId())
                .containsExactlyInAnyOrder(
                        tuple("U", "4", "permission_denied", "pat-002"),
                        tuple("U", "4", "permission_denied", "INS-0000000099"),
                        tuple("U", "4", "permission_denied", "pat-001"));
    }

    @Test
    void noOtherRoleMayChangeAConsent() throws Exception {
        for (String role : List.of("MEDECIN", "RECEPTIONNISTE", "PHARMACIEN", "ANALYSTE_CERT")) {
            // Even with the patient's INS in the token.
            toggle(SALMA, "{\"granted\":true}", user("9", Map.of("ins", SALMA), role))
                    .andExpect(status().isForbidden());
        }
        assertThat(consent("pat-001").granted()).isFalse();
        assertThat(audits.findAll()).hasSize(4).allSatisfy(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.scope()).isEqualTo("consent.write");
        });
    }

    @Test
    void anAnonymousCallIsUnauthenticated() throws Exception {
        mvc.perform(put(url(SALMA)).contentType(MediaType.APPLICATION_JSON).content("{\"granted\":true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void grantedMustBeABoolean() throws Exception {
        for (String body : List.of("{}", "{\"granted\":null}", "{\"granted\":\"true\"}", "{\"granted\":1}", "")) {
            toggle(SALMA, body, patientToken(SALMA)).andExpect(status().isBadRequest());
        }
        assertThat(consent("pat-001").granted()).isFalse();
        assertThat(audits.findAll()).isEmpty();
    }

    @Test
    void aPatientWithoutADossierHereGets404() throws Exception {
        toggle("INS-0000000099", "{\"granted\":true}", patientToken("INS-0000000099"))
                .andExpect(status().isNotFound());
        assertThat(audits.findAll()).extracting(AuditEvent::reason).containsExactly("patient_not_found");
        assertThat(patients.count()).isEqualTo(2);
    }

    @Test
    void aPatientReadsTheirStoredConsentAndTheReadIsLogged() throws Exception {
        read(SALMA, patientToken(SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ins").value(SALMA))
                .andExpect(jsonPath("$.granted").value(false))
                .andExpect(jsonPath("$.updated_at").value(BEFORE.toString()))
                .andExpect(jsonPath("$.updated_by").value("patient"));
        toggle(SALMA, "{\"granted\":true}", patientToken(SALMA)).andExpect(status().isOk());
        read(SALMA, patientToken(SALMA)).andExpect(jsonPath("$.granted").value(true));

        assertThat(audits.findAll())
                .filteredOn(event -> "R".equals(event.action()))
                .extracting(AuditEvent::outcome, AuditEvent::scope, AuditEvent::reason,
                        event -> event.entity().resource(), event -> event.entity().patientId(),
                        event -> event.agent().role())
                .containsExactly(
                        tuple("0", "consent.read", "patient_self_read", "Patient", "pat-001", "PATIENT"),
                        tuple("0", "consent.read", "patient_self_read", "Patient", "pat-001", "PATIENT"));
    }

    @Test
    void aDossierWithNoStoredConsentReadsAsNotGranted() throws Exception {
        mongo.updateFirst(new Query(Criteria.where("_id").is("pat-001")), new Update().unset("research_consent"),
                "patients");
        read(SALMA, patientToken(SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(false))
                .andExpect(content().json("{\"updated_at\":null,\"updated_by\":null}"));
    }

    @Test
    void onlyThePatientThemselvesReadsAConsent() throws Exception {
        read(OMAR, patientToken(SALMA)).andExpect(status().isForbidden());
        // No dossier for the INS (even the caller's own), an S4 id in its place, or a token with no INS.
        read("INS-0000000099", patientToken("INS-0000000099")).andExpect(status().isForbidden());
        read("pat-001", patientToken(SALMA)).andExpect(status().isForbidden());
        read(SALMA, user("3", Map.of(), "PATIENT")).andExpect(status().isForbidden());
        for (String role : List.of("MEDECIN", "RECEPTIONNISTE", "PHARMACIEN", "ANALYSTE_CERT")) {
            read(SALMA, user("9", Map.of("ins", SALMA), role)).andExpect(status().isForbidden());
        }
        read(SALMA, jwt().jwt(token -> token.subject("ms-macert-soc"))).andExpect(status().isForbidden());
        mvc.perform(get(url(SALMA))).andExpect(status().isUnauthorized());

        assertThat(audits.findAll()).hasSize(9).allSatisfy(event -> {
            assertThat(event.action()).isEqualTo("R");
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.scope()).isEqualTo("consent.read");
            assertThat(event.reason()).isEqualTo("permission_denied");
        });
    }

    private ResultActions read(String ins, JwtRequestPostProcessor caller) throws Exception {
        return mvc.perform(get(url(ins)).with(caller));
    }

    private static String url(String ins) {
        return "/fhir/v1/mdp/patient/" + ins + "/research-consent";
    }

    private ResultActions toggle(String ins, String body, JwtRequestPostProcessor caller) throws Exception {
        return mvc.perform(put(url(ins)).with(caller).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Patient.ResearchConsent consent(String patientId) {
        return patients.findById(patientId).orElseThrow().researchConsent();
    }

    private static JwtRequestPostProcessor patientToken(String ins) {
        return user("3", Map.of("ins", ins), "PATIENT");
    }

    private static JwtRequestPostProcessor user(String uid, Map<String, Object> claims, String role) {
        return jwt().jwt(token -> {
            token.claim("uid", uid).claim("roles", List.of(role));
            claims.forEach(token::claim);
        });
    }

    private static Patient patient(String id, String ins) {
        return new Patient(id, ins, null, true, "Alaoui", "Salma", "F", LocalDate.of(1990, 5, 14), null, null,
                null, null, null, List.of(), List.of(), new Patient.ResearchConsent(false, BEFORE, "patient"));
    }
}
