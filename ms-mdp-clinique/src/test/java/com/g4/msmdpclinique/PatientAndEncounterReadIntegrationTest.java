package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Phase 2 read endpoints + POST -> GET round-trip against a real MongoDB. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class PatientAndEncounterReadIntegrationTest extends AbstractMongoIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired PatientRepository patients;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        patients.deleteAll();
        audits.deleteAll();
        mongo.remove(new org.springframework.data.mongodb.core.query.Query(), "counters");

        patients.insert(new Patient(
                "pat-001", "INS-0000000001", "L123456", true, "Alaoui", "Salma", "F",
                LocalDate.of(1990, 5, 14), "12 rue des Orangers", "Rabat", "+212600000000",
                "salma.alaoui@example.ma",
                new Patient.Insurance("CNSS", "CNSS-987654321", "actif", LocalDate.of(2015, 3, 1), null, null),
                List.of(), List.of(),
                new Patient.ResearchConsent(true, Instant.parse("2026-10-02T17:14:00Z"), "patient")));

        consultations.insert(new Consultation(
                "cons-042", "pat-001", "finished", "AMB", "Consultation de médecine générale",
                "Contrôle de la tension artérielle",
                Instant.parse("2026-11-20T08:00:00Z"), Instant.parse("2026-11-20T08:25:00Z"),
                new Consultation.Doctor("INPE000000001", "Bennani", "Youssef", "Médecine générale"),
                new Consultation.Organization("CHU-RAB-01", "CHU Ibn Sina Rabat", "hospital"),
                List.of(), List.of(), List.of(), List.of(), null, List.of()));
    }

    @Test
    void searchesPatientByIns() throws Exception {
        mvc.perform(get("/fhir/v1/mdp/Patient").param("identifier", "INS-0000000001").with(userToken("RECEPTIONNISTE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("Bundle"))
                .andExpect(jsonPath("$.type").value("searchset"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.entry[0].resource.resourceType").value("Patient"))
                .andExpect(jsonPath("$.entry[0].resource.id").value("pat-001"))
                .andExpect(jsonPath("$.entry[0].resource.name[0].family").value("Alaoui"));

        mvc.perform(get("/fhir/v1/mdp/Patient").param("identifier", "INS-9999999999").with(userToken("RECEPTIONNISTE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.entry").isEmpty());
    }

    @Test
    void readsPatientByIdOrInsAndReturns404WhenMissing() throws Exception {
        mvc.perform(get("/fhir/v1/mdp/Patient/pat-001").with(userToken("MEDECIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("pat-001"))
                .andExpect(jsonPath("$.gender").value("female"));

        mvc.perform(get("/fhir/v1/mdp/Patient/INS-0000000001").with(userToken("MEDECIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("pat-001"));

        mvc.perform(get("/fhir/v1/mdp/Patient/pat-999").with(userToken("MEDECIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void listsEncountersByPatientIdOrInsAndSupportsPostThenGetRoundTrip() throws Exception {
        mvc.perform(get("/fhir/v1/mdp/Encounter").param("patient", "INS-0000000001").with(userToken("MEDECIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.entry[0].resource.id").value("cons-042"));

        String createBody = """
                {
                  "resourceType": "Encounter",
                  "status": "arrived",
                  "class": { "code": "AMB" },
                  "type": [{ "text": "Urgence légère" }],
                  "subject": { "reference": "Patient/pat-001" },
                  "period": { "start": "2026-12-05T10:00:00+01:00" },
                  "reasonCode": [{ "text": "Fièvre" }],
                  "serviceProvider": { "reference": "Organization/CHU-RAB-01" }
                }
                """;

        mvc.perform(post("/fhir/v1/mdp/Encounter").with(userToken("RECEPTIONNISTE"))
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("cons-043"));

        mvc.perform(get("/fhir/v1/mdp/Encounter").param("patient", "pat-001").with(userToken("MEDECIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));

        mvc.perform(get("/fhir/v1/mdp/Encounter/cons-043").with(userToken("MEDECIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("cons-043"))
                .andExpect(jsonPath("$.status").value("arrived"))
                .andExpect(jsonPath("$.reasonCode[0].text").value("Fièvre"));
    }

    @Test
    void rejectsUnauthenticatedReads() throws Exception {
        mvc.perform(get("/fhir/v1/mdp/Patient/pat-001"))
                .andExpect(status().isUnauthorized());
    }

    /** The doctor is the one of the seeded cons-042: a doctor only reads patients they have seen. */
    private static JwtRequestPostProcessor userToken(String role) {
        return jwt().jwt(token -> {
            token.subject("user-42").claim("uid", 42L).claim("roles", List.of(role));
            if ("MEDECIN".equals(role)) {
                token.claim("inpe", "INPE000000001");
            }
        });
    }
}
